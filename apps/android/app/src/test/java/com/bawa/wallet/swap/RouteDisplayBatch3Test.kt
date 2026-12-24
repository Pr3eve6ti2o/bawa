package com.bawa.wallet.swap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Batch 3 (minor12h item 3): swap routing shown properly —
 * LI.FI fee step is not a hop, Kyber/Jupiter hop tokens,
 * splits and pools preserved, venue names human.
 */
class RouteDisplayBatch3Test {

    private fun lifiQuote(): SwapQuote {
        val text = javaClass.getResourceAsStream(
            "/lifi-quote-base-eth-usdc.json",
        )!!.bufferedReader().readText()
        return LifiClient.parseQuote(Json.parseToJsonElement(text).jsonObject)
    }

    @Test
    fun lifiFeeStepIsNotAHop() {
        val q = lifiQuote()
        val hops = RouteDisplayPolicy.hops(q.routeSteps)
        assertEquals(1, hops.size)
        assertEquals("Fly", hops[0].toolName)
        assertEquals("ETH → USDC", RouteDisplayPolicy.tokenPath(q.routeSteps))
        assertEquals("Fly", RouteDisplayPolicy.viaLine(q.routeSteps))
        assertEquals("1 hop", RouteDisplayPolicy.hopCountText(q.routeSteps))
        val sheet = RouteDisplayPolicy.sheetPath(q.routeSteps)!!
        assertEquals("ETH ─ Fly → USDC", sheet)
        assertFalse(sheet.contains("Integrator Fee"))
        // Hop amounts/decimals preserved from the step estimate.
        assertEquals(BigInteger("9975000000000000"), hops[0].fromAmount)
        assertEquals(18, hops[0].fromDecimals)
        assertEquals(6, hops[0].toDecimals)
        // Gas breakdown + fee description preserved.
        assertTrue(q.gasCosts.isNotEmpty())
        assertEquals("SEND", q.gasCosts[0].type)
        assertEquals("ETH", q.gasCosts[0].tokenSymbol)
        assertTrue(q.feeCosts[0].description!!.contains("LIFI"))
    }

    @Test
    fun multiHopAndSplitGrammar() {
        fun step(venue: String, from: String, to: String, pct: String? = null) =
            RouteStep(
                type = "swap", toolKey = venue, toolName = venue,
                fromSymbol = from, toSymbol = to,
                fromChainId = 8453, toChainId = 8453,
                percent = pct?.let { BigDecimal(it) },
            )
        val multi = listOf(
            step("uniswapv3", "ETH", "WETH"),
            step("curve", "WETH", "USDC"),
        )
        assertEquals("ETH → WETH → USDC", RouteDisplayPolicy.tokenPath(multi))
        assertEquals("Uniswap v3 → Curve", RouteDisplayPolicy.viaLine(multi))
        assertEquals("2 hops", RouteDisplayPolicy.hopCountText(multi))
        assertEquals(
            "ETH ─ Uniswap v3 → WETH ─ Curve → USDC",
            RouteDisplayPolicy.sheetPath(multi),
        )
        val split = listOf(
            step("orca", "SOL", "USDC", "60"),
            step("raydium", "SOL", "USDC", "40"),
        )
        assertTrue(RouteDisplayPolicy.isSplit(split))
        assertEquals("orca 60% · raydium 40%", RouteDisplayPolicy.viaLine(split))
        assertNull(RouteDisplayPolicy.tokenPath(split))
        assertNull(RouteDisplayPolicy.hopCountText(split))
        // Unknown: no steps -> nulls, caller names aggregator.
        assertNull(RouteDisplayPolicy.viaLine(emptyList()))
        assertEquals("PancakeSwap v3", RouteDisplayPolicy.prettyVenue("pancakeswapv3"))
    }

    @Test
    fun kyberLegsPreservedWithSplitAndPool() {
        val usdc = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
        val weth = "0x4200000000000000000000000000000000000006"
        val summary = Json.parseToJsonElement(
            """
            {"tokenIn":"${KyberClient.NATIVE_SENTINEL}","amountIn":"10000000000000000",
             "tokenOut":"$usdc","amountOut":"14610021","gasUsd":"0.006",
             "l1FeeUsd":"0.00001","extraFee":{"feeAmount":"","feeReceiver":""},
             "route":[[{"pool":"0xpool1","tokenIn":"$weth","tokenOut":"$usdc",
                        "swapAmount":"6000000000000000","amountOut":"8700000",
                        "exchange":"uniswapv3"},
                       {"pool":"0xpool2","tokenIn":"$weth","tokenOut":"$usdc",
                        "swapAmount":"4000000000000000","amountOut":"5800000",
                        "exchange":"uniswapv3"}]],
             "routerAddress":"${KyberClient.ROUTER}","routeID":"r1"}
            """.trimIndent(),
        ).jsonObject
        val build = Json.parseToJsonElement(
            """
            {"amountIn":"10000000000000000","amountOut":"14610020",
             "gasUsd":"0.006","additionalCostUsd":"0.00002",
             "data":"0x00","transactionValue":"10000000000000000",
             "routerAddress":"${KyberClient.ROUTER}"}
            """.trimIndent(),
        ).jsonObject
        val q = KyberClient.parseQuote(
            summary, build, 8453,
            "0x0000000000000000000000000000000000000000", usdc,
            BigInteger("10000000000000000"), slippageBps = 50,
        )
        // Same-exchange split legs are NOT collapsed.
        assertEquals(2, q.routeSteps.size)
        assertEquals("0xpool1", q.routeSteps[0].poolAddress)
        assertEquals(weth, q.routeSteps[0].fromTokenAddress)
        assertEquals(BigInteger("6000000000000000"), q.routeSteps[0].fromAmount)
        assertEquals(0, BigDecimal("60.0").compareTo(q.routeSteps[0].percent))
        assertEquals(0, BigDecimal("40.0").compareTo(q.routeSteps[1].percent))
        assertEquals(
            "Uniswap v3 60% · Uniswap v3 40%",
            RouteDisplayPolicy.viaLine(q.routeSteps),
        )
        assertEquals(0, BigDecimal("0.00002").compareTo(q.l1FeeUsd))
    }

    @Test
    fun jupiterSplitPreserved() {
        val sol = "So11111111111111111111111111111111111111112"
        val usdc = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        val root = Json.parseToJsonElement(
            """
            {"inputMint":"$sol","inAmount":"100000000","outputMint":"$usdc",
             "outAmount":"6972192","otherAmountThreshold":"6937332",
             "slippageBps":50,"priceImpactPct":"0.12","swapUsdValue":"14.61",
             "routePlan":[
               {"swapInfo":{"ammKey":"poolA","label":"Orca",
                 "inputMint":"$sol","outputMint":"$usdc",
                 "inAmount":"60000000","outAmount":"4180000"},"percent":60},
               {"swapInfo":{"ammKey":"poolB","label":"Raydium CLMM",
                 "inputMint":"$sol","outputMint":"$usdc",
                 "inAmount":"40000000","outAmount":"2792192"},"percent":40}]}
            """.trimIndent(),
        ).jsonObject
        val q = JupiterClient.parseQuote(root)
        assertEquals(2, q.routeSteps.size)
        assertEquals("poolA", q.routeSteps[0].ammKey)
        assertEquals(BigInteger("60000000"), q.routeSteps[0].inAmount)
        assertEquals(
            "Orca 60% · Raydium CLMM 40%",
            RouteDisplayPolicy.jupiterViaLine(q.routeSteps),
        )
        assertNull(RouteDisplayPolicy.jupiterHopCountText(q.routeSteps))
        assertEquals(0, BigDecimal("14.61").compareTo(q.swapUsdValue))
        // Sequential hops (each 100%) are not a split.
        val sequential = listOf(
            JupiterClient.JupiterRouteStep(
                "Orca", "p1", sol, usdc, null, null, BigDecimal(100),
            ),
            JupiterClient.JupiterRouteStep(
                "Raydium", "p2", usdc, sol, null, null, BigDecimal(100),
            ),
        )
        assertEquals(
            "Orca → Raydium",
            RouteDisplayPolicy.jupiterViaLine(sequential),
        )
        assertEquals(
            "2 hops", RouteDisplayPolicy.jupiterHopCountText(sequential),
        )
    }
}
