package com.bawa.wallet.send

import com.bawa.wallet.en
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-002: the send error presentation taxonomy. The
 * load-bearing pins: the register's captured blob (an
 * insufficient-funds failure wrapped in a simulation prefix
 * inside a transport wrapper) classifies as insufficient
 * funds — never as a revert — and no presented line ever
 * carries node text (URLs, JSON, wei figures).
 */
class SendErrorPolicyTest {

    // The verbatim blob from QA-REGISTER QA-002's evidence.
    private val qaBlob =
        "Simulation failed (transaction would revert): all RPC endpoints failed for Ethereum: " +
            "RPC error from https://cloudflare-eth.com: " +
            "{\"code\":-32000,\"message\":\"insufficient funds for gas * price + value: " +
            "address 0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb have 1008420 " +
            "want 1000000000000000\"}"

    @Test
    fun insufficientFundsInsideWrappersIsNeverARevert() {
        assertEquals(
            SendErrorKind.INSUFFICIENT_FUNDS,
            SendErrorPresentation.kindOf(qaBlob),
        )
        assertEquals(
            "Not enough ETH to cover the amount plus the network fee.",
            SendErrorPresentation.prepareLine(qaBlob, "ETH").en(),
        )
    }

    @Test
    fun ownInsufficientBalanceMessageClassifiesAsInsufficientFunds() {
        val own = "Insufficient balance: need value 1000 + up to 42000 wei fees, have 100 wei."
        assertEquals(SendErrorKind.INSUFFICIENT_FUNDS, SendErrorPresentation.kindOf(own))
        assertEquals(
            "Not enough ETH to cover the amount plus the network fee.",
            SendErrorPresentation.prepareLine(own, "ETH").en(),
        )
    }

    @Test
    fun genuineRevertClassifiesAsReverted() {
        val revert = "Simulation failed (contract call reverts): execution reverted"
        assertEquals(SendErrorKind.REVERTED, SendErrorPresentation.kindOf(revert))
        assertEquals(
            "The simulation says this transaction would revert, so it was not signed.",
            SendErrorPresentation.prepareLine(revert, "ETH").en(),
        )
    }

    @Test
    fun transportFailureClassifiesAsUnreachable() {
        val transport = "all RPC endpoints failed for Ethereum: failed to connect to " +
            "cloudflare-eth.com/1.1.1.1:443"
        assertEquals(SendErrorKind.UNREACHABLE, SendErrorPresentation.kindOf(transport))
        assertTrue(
            SendErrorPresentation.prepareLine(transport, "ETH").en()
                .startsWith("The network could not be reached"),
        )
        assertTrue(
            SendErrorPresentation.broadcastLine(transport, "ETH").en()
                .contains("may have been sent"),
        )
    }

    @Test
    fun walletAuthoredRefusalsPassThroughVerbatim() {
        val own = "Recipient address is invalid or has a corrupted checksum."
        assertEquals(SendErrorKind.REFUSED, SendErrorPresentation.kindOf(own))
        assertEquals(own, SendErrorPresentation.prepareLine(own, "ETH").en())
        val max = "The maximum can't be calculated right now: the L1 data fee on " +
            "Optimism couldn't be priced. Enter an amount instead."
        assertEquals(max, SendErrorPresentation.prepareLine(max, "ETH").en())
    }

    @Test
    fun rawNodeTextWithoutAKnownClassGetsTheGenericLine() {
        val raw = "RPC error from https://node.example: {\"code\":-32603,\"message\":\"internal error\"}"
        assertEquals(SendErrorKind.UNKNOWN, SendErrorPresentation.kindOf(raw))
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine(raw, "ETH").en(),
        )
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine(null, "ETH").en(),
        )
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine("  ", "ETH").en(),
        )
    }

    @Test
    fun noPresentedLineEverCarriesNodeText() {
        val inputs = listOf(
            qaBlob,
            "Simulation failed (transaction would revert): execution reverted: bad opcode",
            "all RPC endpoints failed for Base: timeout",
            "{\"code\":-32000,\"message\":\"nonce too low\"}",
            "Insufficient balance: need value 5 + up to 3 wei fees, have 2 wei.",
        )
        for (input in inputs) {
            for (line in listOf(
                SendErrorPresentation.prepareLine(input, "ETH").en(),
                SendErrorPresentation.broadcastLine(input, "ETH").en(),
            )) {
                assertFalse(line, line.contains("http"))
                assertFalse(line, line.contains("{"))
                assertFalse(line, line.contains("wei"))
                assertFalse(line, line.contains("RPC error"))
            }
        }
    }
}
