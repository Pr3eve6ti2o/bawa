package com.bawa.wallet.swap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * B5 (R8/R9): the LI.FI multi-route surface — routes
 * parsing (only single-step same-chain routes are
 * executable by this wallet), the routes request shape,
 * the stepTransaction → quote parse (the recorded B18
 * quote fixture has exactly the stepTransaction response
 * shape; the live probe record is in
 * branches/IMPORTEDB5-swap-breadth.md), the route-selection
 * discipline (a worse pick is a G17 decision, never
 * silent), rank+cap, and the spender policy the probed
 * routes actually land on (the Diamond — unchanged).
 */
class ImportedB5SwapBreadthTest {

    private fun fixtureQuote(): SwapQuote =
        LifiClient.parseQuote(
            Json.parseToJsonElement(
                javaClass.getResourceAsStream("/lifi-quote-base-eth-usdc.json")!!
                    .bufferedReader().readText(),
            ).jsonObject,
        )

    private fun routesJson(vararg routes: String): String =
        """{"routes":[${routes.joinToString(",")}]}"""

    private fun stepJson(tool: String, fromChain: Long, toChain: Long): String =
        """{"id":"step-$tool","type":"lifi","tool":"$tool",""" +
            """"action":{"fromChainId":$fromChain,"toChainId":$toChain,""" +
            """"fromToken":{"address":"0x0000000000000000000000000000000000000000"},""" +
            """"toToken":{"address":"0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"},""" +
            """"fromAmount":"10000000000000000"}}"""

    private fun routeJson(
        tool: String,
        fromChain: Long = 8453,
        toChain: Long = 8453,
        switchChain: Boolean = false,
        steps: String = stepJson(tool, fromChain, toChain),
    ): String =
        """{"id":"route-$tool","containsSwitchChain":$switchChain,"steps":[$steps]}"""

    // ---- parseRoutes ---------------------------------------------------

    @Test
    fun parseRoutesKeepsOnlySingleStepSameChainRoutes() {
        val root = Json.parseToJsonElement(
            routesJson(
                routeJson("paraswap"),
                routeJson("twostep", steps = stepJson("a", 8453, 8453) + "," + stepJson("b", 8453, 8453)),
                routeJson("switcher", switchChain = true),
                routeJson("crosschain", toChain = 42161),
                """{"id":"route-noaction","containsSwitchChain":false,"steps":[{"id":"s","type":"lifi","tool":"x"}]}""",
                routeJson("okx"),
            ),
        ).jsonObject
        val steps = LifiClient.parseRoutes(root)
        assertEquals(listOf("paraswap", "okx"), steps.map { it["tool"]!!.jsonPrimitive.content })
    }

    @Test
    fun parseRoutesToleratesMissingAndMalformedRoutes() {
        assertTrue(LifiClient.parseRoutes(Json.parseToJsonElement("{}").jsonObject).isEmpty())
        assertTrue(LifiClient.parseRoutes(Json.parseToJsonElement("""{"routes":[]}""").jsonObject).isEmpty())
        assertTrue(
            LifiClient.parseRoutes(
                Json.parseToJsonElement("""{"routes":[42,"x",null]}""").jsonObject,
            ).isEmpty(),
        )
        assertTrue(
            LifiClient.parseRoutes(
                Json.parseToJsonElement("""{"routes":[{"id":"r","steps":"nope"}]}""").jsonObject,
            ).isEmpty(),
        )
    }

    // ---- routes request --------------------------------------------------

    @Test
    fun routesRequestPinsFieldsAndRefusesSwitchChain() {
        val body = Json.parseToJsonElement(
            LifiClient.routesRequestJson(
                fromChainId = 8453,
                toChainId = 8453,
                fromToken = "0x0000000000000000000000000000000000000000",
                toToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
                fromAmount = BigInteger("10000000000000000"),
                fromAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                slippage = 0.005,
            ),
        ).jsonObject
        assertEquals("8453", body["fromChainId"]!!.jsonPrimitive.content)
        assertEquals("8453", body["toChainId"]!!.jsonPrimitive.content)
        assertEquals(
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            body["toTokenAddress"]!!.jsonPrimitive.content,
        )
        assertEquals("10000000000000000", body["fromAmount"]!!.jsonPrimitive.content)
        val options = body["options"]!!.jsonObject
        assertEquals("0.005", options["slippage"]!!.jsonPrimitive.content)
        assertEquals("false", options["allowSwitchChain"]!!.jsonPrimitive.content)
    }

    // ---- stepTransaction shape ------------------------------------------

    @Test
    fun stepTransactionResponseParsesToDiamondQuote() {
        // The recorded fixture is a /quote response; the
        // stepTransaction response probed live (10 Dec 2026)
        // has the identical action/estimate/
        // transactionRequest shape and parses through the
        // same parser — target and spender are the Diamond.
        val q = fixtureQuote()
        assertEquals(SwapService.LIFI_DIAMOND, q.txTo)
        assertEquals(SwapService.LIFI_DIAMOND, q.approvalAddress)
    }

    // ---- selection discipline -------------------------------------------

    @Test
    fun selectionOfHeldRouteIsDirect() {
        val held = fixtureQuote()
        assertEquals(
            RouteSelectionPolicy.Decision.DIRECT,
            RouteSelectionPolicy.decision(held, held),
        )
    }

    @Test
    fun selectionOfBetterRouteIsDirect() {
        val held = fixtureQuote()
        val better = held.copy(
            id = "better",
            toAmount = held.toAmount + BigInteger("1000"),
            toAmountMin = held.toAmountMin + BigInteger("1000"),
        )
        assertEquals(
            RouteSelectionPolicy.Decision.DIRECT,
            RouteSelectionPolicy.decision(held, better),
        )
    }

    @Test
    fun selectionOfWorseByOutputRequiresDiff() {
        val held = fixtureQuote()
        val worse = held.copy(
            id = "worse",
            toAmount = held.toAmount - BigInteger("1000"),
            toAmountMin = held.toAmountMin - BigInteger("1000"),
        )
        assertEquals(
            RouteSelectionPolicy.Decision.REQUIRES_DIFF,
            RouteSelectionPolicy.decision(held, worse),
        )
    }

    @Test
    fun selectionOfWorseByFeeRequiresDiff() {
        val held = fixtureQuote()
        val pricier = held.copy(
            id = "pricier",
            gasCostUsd = (held.gasCostUsd ?: BigDecimal.ZERO) + BigDecimal("1.50"),
        )
        assertEquals(
            RouteSelectionPolicy.Decision.REQUIRES_DIFF,
            RouteSelectionPolicy.decision(held, pricier),
        )
    }

    @Test
    fun selectionWithUnknownImpactRequiresDiff() {
        val held = fixtureQuote()
        assertTrue(held.fromAmountUsd != null && held.toAmountUsd != null)
        val unmeasurable = held.copy(id = "unmeasurable", fromAmountUsd = null, toAmountUsd = null)
        assertEquals(
            RouteSelectionPolicy.Decision.REQUIRES_DIFF,
            RouteSelectionPolicy.decision(held, unmeasurable),
        )
    }

    // ---- rank + cap -------------------------------------------------------

    @Test
    fun rankAndCapRanksDropsBelowHalfAndCaps() {
        val base = fixtureQuote()
        fun q(id: String, usd: String) = base.copy(id = id, toAmountUsd = BigDecimal(usd))
        val ranked = RouteSelectionPolicy.rankAndCap(
            listOf(
                q("a", "100"), q("b", "99"), q("c", "98"), q("d", "97"),
                q("e", "96"), q("f", "95"), q("g", "40"),
            ),
        )
        // g is below 50% of the best and drops; the cap
        // keeps the best five of the six survivors.
        assertEquals(listOf("a", "b", "c", "d", "e"), ranked.map { it.id })
        assertEquals(RouteSelectionPolicy.MAX_ROUTES_KEPT, ranked.size)
    }

    // ---- spender policy: the probed routes land on existing entries ------

    @Test
    fun policyAllowsExactlyTheProbeEvidencedPairs() {
        // Live probes (10 Dec 2026): every stepTransaction on
        // Base and Ethereum targeted + approved the Diamond;
        // Linea's targeted + approved its own Diamond. Both
        // were already in policy — R8 needed no widening.
        assertEquals(
            SpenderPolicy.Result.Allowed,
            SpenderPolicy.check(8453, SwapService.LIFI_DIAMOND, SwapService.LIFI_DIAMOND),
        )
        assertEquals(
            SpenderPolicy.Result.Allowed,
            SpenderPolicy.check(1, SwapService.LIFI_DIAMOND, SwapService.LIFI_DIAMOND),
        )
        val linea = "0xde1e598b81620773454588b85d6b5d4eec32573e"
        assertEquals(
            SpenderPolicy.Result.Allowed,
            SpenderPolicy.check(59144, linea, linea),
        )
        // And breadth did not leak: a chain with no LI.FI
        // evidence (Sei, 1329) still fails closed even for
        // the Diamond address.
        val refused = SpenderPolicy.check(1329, SwapService.LIFI_DIAMOND, SwapService.LIFI_DIAMOND)
        assertTrue(refused is SpenderPolicy.Result.Refused)
        assertFalse(SpenderPolicy.isKnownSpender(1329, SwapService.LIFI_DIAMOND))
    }
}
