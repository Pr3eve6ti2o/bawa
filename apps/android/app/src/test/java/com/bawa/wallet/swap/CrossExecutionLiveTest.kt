package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Wave3 LIVE cross-chain quote/review — quote only, test
 * address, nothing signed or broadcast. Fetches one LI.FI
 * cross quote restricted to admitted bridges with
 * toAddress = owner and runs the full request-bound
 * execution validation over the real calldata.
 */
class CrossExecutionLiveTest {

    private val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun liveCrossQuoteValidatesForExecution() = runBlocking {
        val request = CrossUserRequest(
            fromChainId = 8453, toChainId = 42161,
            fromToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            toToken = "0xaf88d065e77c8cC2239327C5EDb3A432268e5831",
            fromAmount = BigInteger("10000000"),
            recipient = owner,
        )
        val quote = LifiClient.getQuote(
            fromChainId = request.fromChainId,
            toChainId = request.toChainId,
            fromToken = request.fromToken,
            toToken = request.toToken,
            fromAmount = request.fromAmount,
            fromAddress = owner,
            slippage = 0.005,
            toAddress = owner,
            allowBridges = DiamondCalldata.ALLOW_BRIDGES,
        )
        println(
            "CROSS-EXEC tool=${quote.tool} to=${quote.toAmount} " +
                "min=${quote.toAmountMin} recipient=${quote.recipient} " +
                "eta=${quote.executionDurationSec}",
        )
        assertTrue(quote.tool in DiamondCalldata.ADMITTED_TOOLS)
        assertEquals(owner, quote.recipient)
        // The whole gate: request match, Diamond policy,
        // BridgeData decode, destination-minimum word.
        CrossExecution.validate(Chain.BASE, quote, request)
        val decoded = DiamondCalldata.decode(quote.txData)
        assertEquals(owner.lowercase(), decoded.receiver)
        assertEquals(42161L, decoded.destinationChainId)
        Unit
    }
}
