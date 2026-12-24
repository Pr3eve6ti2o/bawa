package com.bawa.wallet.ui

import com.bawa.wallet.en
import com.bawa.wallet.data.ContactShaping
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.send.SimulationChanges
import com.bawa.wallet.swap.QuoteFreshness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * BUGFIX B5 angle-gap regressions: double-submit guards,
 * tiny/huge amounts, long names/addresses, expired quote,
 * insufficient balance/gas, offline wording, Widget
 * round-trip policy, contacts shaping.
 */
class BugfixB5Test {

    private fun src(relative: String): String {
        val f = listOf(
            File("app/src/main/java/com/bawa/wallet/$relative"),
            File("src/main/java/com/bawa/wallet/$relative"),
        ).first { it.exists() }
        return f.readText()
    }

    @Test fun tinyAmountNeverRendersZero() {
        assertEquals("<0.000001 ETH", formatTokenAmount(BigInteger.ONE, 18, "ETH"))
        assertEquals("<0.000001 ETH", formatTokenAmount(BigInteger("999999999999"), 18, "ETH"))
        assertEquals("0 ETH", formatTokenAmount(BigInteger.ZERO, 18, "ETH"))
        assertEquals("0.000001 ETH", formatTokenAmount(BigInteger("1000000000000"), 18, "ETH"))
    }

    @Test fun simulationAmountParityTiny() {
        assertEquals(
            formatTokenAmount(BigInteger.ONE, 18, "ETH"),
            SimulationChanges.formatAmount(BigInteger.ONE, 18, "ETH"),
        )
        assertEquals(
            formatTokenAmount(BigInteger("1234567890123456789"), 18, "ETH"),
            SimulationChanges.formatAmount(BigInteger("1234567890123456789"), 18, "ETH"),
        )
    }

    @Test fun hugeAmountExactPlain() {
        val raw = BigInteger("123456789012345678901234567890")
        assertEquals(
            "123,456,789,012.345678 ETH", // round 3: grouped display, exact value
            formatTokenAmount(raw, 18, "ETH"),
        )
        assertEquals(raw, parseAmount("123456789012.345678901234567890", 18))
    }

    @Test fun parseAmountTinyHugeInvalid() {
        assertEquals(BigInteger.ONE, parseAmount("0.000000000000000001", 18))
        assertNull(parseAmount("0.0000000000000000001", 18)) // below 1 wei: exact-or-null
        assertNull(parseAmount("-1", 18))
        assertNull(parseAmount("", 18))
        assertNull(parseAmount("1,000", 18))
        assertNull(parseAmount("abc", 18))
    }

    @Test fun expiredQuoteBoundaries() {
        assertEquals(QuoteFreshness.State.FRESH, QuoteFreshness.state(0))
        assertEquals(QuoteFreshness.State.FRESH, QuoteFreshness.state(26_999))
        assertEquals(QuoteFreshness.State.BUFFER, QuoteFreshness.state(27_000))
        assertEquals(QuoteFreshness.State.BUFFER, QuoteFreshness.state(29_999))
        assertEquals(QuoteFreshness.State.EXPIRED, QuoteFreshness.state(30_000))
        assertEquals(QuoteFreshness.State.EXPIRED, QuoteFreshness.state(3_600_000))
        assertEquals(0, QuoteFreshness.secondsLeft(30_000))
    }

    @Test fun insufficientBalanceGasWording() {
        val line = SendErrorPresentation.prepareLine(
            "insufficient funds for gas * price + value", "ETH",
        ).en()
        assertEquals("Not enough ETH to cover the amount plus the network fee.", line)
        assertEquals(
            line,
            SendErrorPresentation.broadcastLine("Insufficient balance", "ETH").en(),
        )
    }

    @Test fun offlineWordingPlainNoRaw() {
        val line = SendErrorPresentation.prepareLine(
            "all RPC endpoints failed: Unable to resolve host https://rpc.example {\"x\":1}",
            "ETH",
        ).en()
        assertTrue(line.contains("could not be reached"))
        assertTrue(line.contains("Nothing was signed"))
        assertFalse(line.contains("http"))
        assertFalse(line.contains("{"))
    }



    @Test fun contactsLongNameNoteCaps() {
        assertEquals(40, ContactShaping.cleanName("  " + "A".repeat(80)).length)
        assertEquals(200, ContactShaping.cleanNote("n".repeat(500)).length)
        assertEquals("", ContactShaping.cleanName("   "))
    }

    @Test fun longAddressGroupedAndPreview() {
        val addr = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
        assertEquals(addr, AddressFormat.grouped(addr).replace(" ", "").replace("\n", ""))
        // RETEST10H SA-30: one preview shape, 10/8.
        assertEquals("0xd8dA6BF2…7aA96045", AddressFormat.preview(addr))
        val long = "a".repeat(200)
        assertEquals(long, AddressFormat.grouped(long).replace(" ", "").replace("\n", ""))
        assertEquals(19, AddressFormat.preview(long).length)
    }

    @Test fun doubleSubmitGuardsSendSwapSourcePin() {
        val send = src("ui/screens/Send.kt")
        assertTrue(send.contains("if (busy) return@review // B5 double-submit guard"))
        assertTrue(send.contains("if (busy) return@execute // B5 double-submit guard"))
        val swap = src("ui/screens/Swap.kt")
        assertTrue(swap.contains("if (busy) return // B5 double-submit guard"))
        assertTrue(swap.contains("if (executing) return@execute // B5 double-submit guard"))
        // B1: literal tokenised; floor unchanged (TouchTarget=48).
        assertTrue(swap.contains("heightIn(min = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)"))
    }

    @Test fun doubleSubmitGuardsCreateUnlockSourcePin() {
        val vm = src("ui/WalletViewModel.kt")
        // Both async lifecycle entries refuse re-entry while busy.
        assertEquals(3, Regex("if \\(_lifecycleBusy\\.value\\)").findAll(vm).count())
    }

    @Test fun sendCtaBusyAndMissingStep() {
        assertFalse(
            MoneyScreensPolicy.sendCtaEnabled(
                hasAsset = true, hasRecipient = true,
                amountAboveZero = true, busy = true,
            ),
        )
        assertTrue(
            MoneyScreensPolicy.sendCtaEnabled(
                hasAsset = true, hasRecipient = true,
                amountAboveZero = true, busy = false,
            ),
        )
        assertEquals(
            "Enter amount",
            MoneyScreensPolicy.sendCtaLabel(true, true, false),
        )
    }

    @Test fun rotationNotLockedSourcePin() {
        val manifest = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml"),
        ).first { it.exists() }.readText()
        assertFalse(manifest.contains("screenOrientation"))
    }
}
