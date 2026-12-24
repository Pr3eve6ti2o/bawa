package com.bawa.wallet.swap

import java.math.BigInteger

/**
 * F5 (DL-219 swap-fixture leg + PRACTICES #4): the ONE shared
 * SwapQuote fixture builder for the swap safety suites. Before
 * this, SwapSafetyTest and SwapB15Test each rebuilt the same
 * Base native->USDC LI.FI quote by hand; a SwapQuote field added
 * in main had to be patched into every copy. Defaults are the
 * canonical passing quote; tests override only the field under
 * test, so a failure names exactly one deviation.
 */
object SwapQuoteFixtures {
    const val BASE_USDC = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    const val NATIVE_ZERO = "0x0000000000000000000000000000000000000000"
    val AMOUNT: BigInteger = BigInteger("10000000000000000")

    fun quote(
        txTo: String = SwapService.LIFI_DIAMOND,
        txData: String = "0x12345678",
        fromAmount: BigInteger = AMOUNT,
        txValue: BigInteger = AMOUNT,
        fromToken: String = NATIVE_ZERO,
        toToken: String = BASE_USDC,
        toChainId: Long = 8453,
        approvalAddress: String? = SwapService.LIFI_DIAMOND,
    ) = SwapQuote(
        id = "test", tool = "test",
        fromChainId = 8453, toChainId = toChainId,
        fromToken = fromToken, toToken = toToken,
        fromAmount = fromAmount, toAmount = BigInteger("9900000"),
        toAmountMin = BigInteger("9800000"),
        approvalAddress = approvalAddress,
        txTo = txTo, txData = txData, txValue = txValue,
        txGasLimit = BigInteger.valueOf(300_000),
    )
}
