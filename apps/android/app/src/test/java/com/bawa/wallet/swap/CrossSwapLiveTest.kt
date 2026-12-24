package com.bawa.wallet.swap

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Mega LIVE cross-swap quote test — quote-only, test
 * address, nothing signed, no real funds. Relay keyless
 * throttling (429) and gas.zip illiquidity are recorded
 * as source failures, not test failures; at least one
 * EVM source and STON.fi must answer.
 */
class CrossSwapLiveTest {

    private val user = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test fun liveCrossEvmAutoroute() = runBlocking {
        val result = CrossSwapQuotes.evm(
            fromChainId = 8453,
            toChainId = 42161,
            fromToken = "0x0000000000000000000000000000000000000000",
            toToken = "0x0000000000000000000000000000000000000000",
            fromAmount = BigInteger("10000000000000000"),
            fromAddress = user,
            fromNetwork = "Base",
            toNetwork = "Arbitrum",
            fromSymbol = "ETH",
            toSymbol = "ETH",
        )
        println("CROSS ranked:")
        result.ranked.forEach {
            println(
                "  ${it.source} out=${it.toAmount} " +
                    "outUsd=${it.toAmountUsd} gasUsd=${it.gasCostUsd} " +
                    "net=${it.netValueUsd()} via=${it.via} " +
                    "exec=${it.executable} limit=${it.limitation}",
            )
        }
        println("CROSS failures: ${result.failures}")
        assertTrue(result.ranked.isNotEmpty())
        assertTrue(result.ranked.all { it.toAmount.signum() > 0 })
        assertTrue(
            result.ranked.all {
                it.toAmountMin == null || it.toAmountMin <= it.toAmount
            },
        )
    }

    @Test fun liveStonSimulate() = runBlocking {
        val quote = StonFiClient.simulate(
            StonFiClient.QuoteRequest(
                offerAddress = StonFiClient.TON_ADDRESS,
                askAddress =
                    "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs",
                units = BigInteger("1000000000"),
                slippageTolerance = BigDecimal("0.01"),
                offerSymbol = "TON",
                askSymbol = "USDT",
                askDecimals = 6,
            ),
        )
        println(
            "STON out=${quote.cross.toAmount} min=${quote.cross.toAmountMin} " +
                "router=${quote.routerAddress} fee%=${quote.feePercent} " +
                "impact=${quote.priceImpact} fwdGas=${quote.forwardGasNano} " +
                "estGas=${quote.estimatedGasNano}",
        )
        assertTrue(quote.cross.toAmount.signum() > 0)
    }
}
