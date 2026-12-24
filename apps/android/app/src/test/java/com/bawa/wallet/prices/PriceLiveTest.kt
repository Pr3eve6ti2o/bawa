package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** LIVE DexScreener batch: majors on Ethereum + Base must price sanely. */
class PriceLiveTest {
    @Test
    fun liveBatchPrices() = runBlocking {
        val service = PriceService()
        val prices = service.fetchPrices(
            chains = listOf(Chain.ETHEREUM, Chain.BASE),
            contracts = setOf(
                1L to "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2", // WETH
                1L to "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", // USDC
                1L to "0xdAC17F958D2ee523a2206206994597C13D831ec7", // USDT
                8453L to "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", // Base USDC
            ),
        )
        val weth = prices[1L to "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"]
        val usdc = prices[1L to "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"]
        val usdt = prices[1L to "0xdac17f958d2ee523a2206206994597c13d831ec7"]
        val baseUsdc = prices[8453L to "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"]
        val nativeEth = prices[1L to PriceService.NATIVE_KEY]
        assertTrue("WETH priced > 100: $weth", weth != null && weth > BigDecimal("100"))
        assertTrue("USDC ~1: $usdc", usdc != null && usdc > BigDecimal("0.95") && usdc < BigDecimal("1.05"))
        assertTrue("USDT ~1: $usdt", usdt != null && usdt > BigDecimal("0.95") && usdt < BigDecimal("1.05"))
        assertTrue("Base USDC ~1: $baseUsdc", baseUsdc != null && baseUsdc > BigDecimal("0.95") && baseUsdc < BigDecimal("1.05"))
        assertTrue("native ETH priced via WETH: $nativeEth", nativeEth != null && nativeEth > BigDecimal("100"))
        println("DexScreener live OK: WETH=$weth USDC=$usdc USDT=$usdt baseUSDC=$baseUsdc")
    }
}
