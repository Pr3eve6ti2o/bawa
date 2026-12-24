package com.bawa.wallet.swap

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** LIVE LI.FI quote test: ETH -> USDC on Base must return a valid, safe route. */
class SwapQuoteLiveTest {
    @Test
    fun liveQuoteEthToUsdcOnBase() = runBlocking {
        val fromAddress = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
        val amount = BigInteger("10000000000000000") // 0.01 ETH
        val quote = LifiClient.getQuote(
            fromChainId = 8453,
            toChainId = 8453,
            fromToken = "0x0000000000000000000000000000000000000000",
            toToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            fromAmount = amount,
            fromAddress = fromAddress,
        )
        assertEquals(8453L, quote.fromChainId)
        assertTrue("toAmount should be > 0", quote.toAmount.signum() > 0)
        assertTrue("toAmountMin <= toAmount", quote.toAmountMin <= quote.toAmount)
        SwapService().validateQuote(
            quote,
            "0x0000000000000000000000000000000000000000",
            amount,
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            8453,
        )
        println("LI.FI quote OK: tool=${quote.tool} toAmount=${quote.toAmount} target=${quote.txTo}")
    }
}
