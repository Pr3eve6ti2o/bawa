package com.bawa.wallet.send

import com.bawa.wallet.en
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F-03 (deep-level ui-screens-LZ): the non-EVM /
 * replacement sites that used to interpolate e.message
 * directly into the UI now route through the same classified
 * presentation the EVM send and NonEvm paths use (QA-002).
 * The routed sites are pure call sites of
 * [SendErrorPresentation] — prepare phase → prepareLine,
 * broadcast/execute phase → broadcastLine, native symbol SOL
 * for the SolanaExtras legs and the chain's own symbol for
 * the EVM legs — so the mapping is pinned here at that seam:
 * raw node/RPC text (URLs, JSON, wei figures) never reaches a
 * presented line, and the wallet's own plain-language refusals
 * (the signable/step-up refusals, SendBlockedException
 * reasons) pass through verbatim. Pre-fix, every input below
 * was rendered on the surface exactly as written.
 */
class Wave2IErrorPresentationTest {

    private val solanaRawBlob =
        "RPC error from https://api.mainnet-beta.solana.com: " +
            "{\"code\":-32002,\"message\":\"Transaction simulation failed: " +
            "Error processing Instruction 0: custom program error: 0x1\"}"

    private val evmRawBlob =
        "all RPC endpoints failed for Base: RPC error from https://mainnet.base.org: " +
            "{\"code\":-32000,\"message\":\"insufficient funds for gas * price + value: " +
            "have 100 wei\"}"

    @Test
    fun solanaBroadcastLegsNeverShowRawRpcText() {
        // SolanaExtras SPL send / deactivate / withdraw / stake
        // execute / Jupiter swap — all broadcastLine(raw, "SOL").
        val line = SendErrorPresentation.broadcastLine(solanaRawBlob, "SOL").en()
        assertEquals("It may have been sent — check Activity before retrying.", line)
        assertFalse(line.contains("http"))
        assertFalse(line.contains("{"))
        assertFalse(line.contains("0x1"))
    }

    @Test
    fun solanaInsufficientFundsNamesSolNotTheToken() {
        // The fee on every SolanaExtras leg is paid in SOL,
        // whatever token is moving.
        val raw = "Transaction simulation failed: insufficient funds for rent"
        assertEquals(
            "Not enough SOL to cover the amount plus the network fee.",
            SendErrorPresentation.broadcastLine(raw, "SOL").en(),
        )
    }

    @Test
    fun solanaPrepareLegsUseThePrepareLines() {
        // Stake prepare / Jupiter quote / Jupiter build —
        // prepareLine(raw, "SOL"): nothing signed yet.
        val transport = "all RPC endpoints failed for Solana: timeout"
        assertTrue(
            SendErrorPresentation.prepareLine(transport, "SOL").en()
                .startsWith("The network could not be reached to run the checks."),
        )
        val revert = "Simulation failed: execution reverted"
        assertEquals(
            "The simulation says this transaction would revert, so it was not signed.",
            SendErrorPresentation.prepareLine(revert, "SOL").en(),
        )
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine(solanaRawBlob, "SOL").en(),
        )
    }

    @Test
    fun evmExecuteLegsClassifyThroughTheBroadcastLines() {
        // Positions claim execute, Swap execute, ReplacementReview
        // execute — broadcastLine(raw, nativeSymbol).
        // The insufficient-funds class hides inside the transport
        // wrapper and must win, exactly as on Send.
        assertEquals(
            SendErrorKind.INSUFFICIENT_FUNDS,
            SendErrorPresentation.kindOf(evmRawBlob),
        )
        assertEquals(
            "Not enough ETH to cover the amount plus the network fee.",
            SendErrorPresentation.broadcastLine(evmRawBlob, "ETH").en(),
        )
        assertEquals(
            "The network refused this transaction — it would revert.",
            SendErrorPresentation.broadcastLine("execution reverted: bad opcode", "ETH").en(),
        )
        assertEquals(
            "It may have been sent — check Activity before retrying.",
            SendErrorPresentation.broadcastLine(null, "ETH").en(),
        )
    }

    @Test
    fun swapQuoteFetchUsesThePrepareLine() {
        // Swap's manual quote fetch is a preparation failure:
        // a raw LI.FI/RPC body gets the generic prepare line,
        // never the surface.
        val raw = "RPC error from https://li.quest: {\"code\":-32603,\"message\":\"no route\"}"
        assertEquals(
            "Could not prepare this transaction.",
            SendErrorPresentation.prepareLine(raw, "ETH").en(),
        )
    }

    @Test
    fun walletAuthoredRefusalsPassThroughVerbatimAtTheRoutedSites() {
        // The signing legs' real failures are the wallet's
        // own refusals (watch-only, step-up, locked) — written
        // for the user, carrying no raw markers, so the
        // classifier passes them through word for word, and a
        // SendBlockedException reason does the same on the
        // Swap/ReplacementReview execute legs.
        val watchOnly = "Watch-only account — this account can't sign. " +
            "Switch to one of your own accounts to sign."
        assertEquals(
            watchOnly,
            SendErrorPresentation.prepareLine(watchOnly, "ETH").en(),
        )
        val blocked = "This transfer was blocked by the wallet's safety checks."
        assertEquals(
            blocked,
            SendErrorPresentation.broadcastLine(blocked, "ETH").en(),
        )
    }

    @Test
    fun replacementClassificationInputIsNotThePresentedLine() {
        // ReplacementReview (F-14) still classifies on the RAW
        // message internally ("nonce too low" / "replacement
        // underpriced") — that input is never what renders: a
        // raw blob carrying the nonce wording classifies to a
        // plain presented line with no node text in it.
        val raw = "{\"code\":-32000,\"message\":\"nonce too low\"}"
        val line = SendErrorPresentation.broadcastLine(raw, "ETH").en()
        assertFalse(line.contains("{"))
        assertFalse(line.contains("nonce"))
        assertEquals("Could not prepare this transaction.", SendErrorPresentation.prepareLine(raw, "ETH").en())
    }

    @Test
    fun noRoutedLineCarriesRawMarkers() {
        val inputs = listOf(solanaRawBlob, evmRawBlob, null, "  ")
        for (input in inputs) {
            for (line in listOf(
                SendErrorPresentation.prepareLine(input, "SOL").en(),
                SendErrorPresentation.broadcastLine(input, "SOL").en(),
                SendErrorPresentation.prepareLine(input, "ETH").en(),
                SendErrorPresentation.broadcastLine(input, "ETH").en(),
            )) {
                assertFalse(line, line.contains("http"))
                assertFalse(line, line.contains("{"))
                assertFalse(line, line.contains("RPC error"))
            }
        }
    }
}
