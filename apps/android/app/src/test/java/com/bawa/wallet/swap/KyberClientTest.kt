package com.bawa.wallet.swap

import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.chains.Hex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * CMP-02/R8 KyberSwap second source (11 Dec 2026). The
 * fixtures carry the live-probed Base shapes (native
 * sentinel all-e, router 0x6131…37b5, empty extraFee,
 * gasUsd + additionalCostUsd); the parse must produce a
 * SwapQuote that passes the SAME gates as LI.FI, and
 * every integrity deviation must refuse the quote.
 */
class KyberClientTest {

    private val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val weth = "0x4200000000000000000000000000000000000006"
    private val nativeZero = "0x0000000000000000000000000000000000000000"
    private val amount = BigInteger("10000000000000000")
    private val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val ownerCalldata =
        "0xe21fd0e9" + "000000000000000000000000" +
            owner.removePrefix("0x").lowercase() + "00".repeat(32)

    private fun summary(
        tokenIn: String = KyberClient.NATIVE_SENTINEL,
        tokenOut: String = usdc.lowercase(),
        amountIn: String = amount.toString(),
        router: String = KyberClient.ROUTER,
        extraFee: String = """{"feeAmount":"","chargeFeeBy":"","isInBps":false,"feeReceiver":""}""",
    ) = Json.parseToJsonElement(
        """
        {"tokenIn":"$tokenIn","amountIn":"$amountIn","amountInUsd":"14.612081031832476",
         "tokenOut":"$tokenOut","amountOut":"14610021","amountOutUsd":"14.61638973282645",
         "gas":"708285","gasPrice":"6000000","gasUsd":"0.0062097106881788796",
         "l1FeeUsd":"0.000009029177256993176","extraFee":$extraFee,
         "route":[[{"exchange":"uniswapv3"}]],"routeID":"route-1",
         "routerAddress":"$router","checksum":"abc","timestamp":1}
        """.trimIndent(),
    ).jsonObject

    private fun build(
        amountOut: String = "14610020",
        router: String = KyberClient.ROUTER,
        txValue: String = amount.toString(),
        gasUsd: String? = "0.0062097106881788796",
    ) = Json.parseToJsonElement(
        """
        {"amountIn":"$amount","amountInUsd":"14.609909537724409",
         "amountOut":"$amountOut","amountOutUsd":"14.635515756101759",
         "gas":"708285",${gasUsd?.let { "\"gasUsd\":\"$it\"," } ?: ""}
         "additionalCostUsd":"0.000010686101750699736",
         "data":"$ownerCalldata","transactionValue":"$txValue",
         "routerAddress":"$router"}
        """.trimIndent(),
    ).jsonObject

    private fun parseNative(
        summary: kotlinx.serialization.json.JsonObject = summary(),
        build: kotlinx.serialization.json.JsonObject = build(),
        chainId: Long = 8453,
    ) = KyberClient.parseQuote(
        summary, build, chainId, nativeZero, usdc, amount, slippageBps = 50,
    )

    @Test
    fun nativeQuoteParsesAndPassesTheSameGates() {
        val q = parseNative()
        assertEquals(SwapQuote.SOURCE_KYBER, q.source)
        assertEquals("KyberSwap", q.toolDisplayName)
        assertEquals(KyberClient.ROUTER, q.txTo)
        assertEquals(KyberClient.ROUTER, q.approvalAddress)
        assertEquals(amount, q.txValue)
        assertEquals(BigInteger("14610020"), q.toAmount)
        // Min = amountOut x (1 - 50bps), floored.
        assertEquals(BigInteger("14536969"), q.toAmountMin)
        assertTrue(q.feeCosts.isEmpty())
        // The existing gates, unweakened:
        SwapService().validateQuote(q, nativeZero, amount, usdc, 8453)
        SwapService().verifyCalldata(q, owner)
        assertEquals(
            "KyberSwap Router",
            SpenderPolicy.nameFor(8453, KyberClient.ROUTER),
        )
    }

    @Test
    fun gasCostIncludesL1AdditionalCost() {
        val q = parseNative()
        val expected = BigDecimal("0.0062097106881788796") +
            BigDecimal("0.000010686101750699736")
        assertEquals(0, expected.compareTo(q.gasCostUsd))
        // And the net figure subtracts the whole of it.
        val net = NetOfGasRanking.netValueUsd(q)!!
        assertEquals(0, (q.toAmountUsd!! - expected).compareTo(net))
    }

    @Test
    fun missingGasUsdLeavesNetUnknownNeverZero() {
        val summaryNoGas = Json.parseToJsonElement(
            summary().toString().replace(
                "\"gasUsd\":\"0.0062097106881788796\",", "",
            ),
        ).jsonObject
        val q = parseNative(summary = summaryNoGas, build = build(gasUsd = null))
        assertNull(q.gasCostUsd)
        assertNull(NetOfGasRanking.netValueUsd(q))
    }

    @Test
    fun tokenQuoteApprovesExactAmountToRouterOnly() {
        val tokenAmount = BigInteger("10000000")
        val q = KyberClient.parseQuote(
            summary(
                tokenIn = usdc.lowercase(),
                tokenOut = KyberClient.NATIVE_SENTINEL,
                amountIn = tokenAmount.toString(),
            ),
            build(txValue = "0").let {
                Json.parseToJsonElement(
                    it.toString().replace(
                        "\"amountIn\":\"$amount\"",
                        "\"amountIn\":\"$tokenAmount\"",
                    ),
                ).jsonObject
            },
            chainId = 8453,
            requestedFromToken = usdc,
            requestedToToken = nativeZero,
            requestedFromAmount = tokenAmount,
            slippageBps = 50,
        )
        assertEquals(BigInteger.ZERO, q.txValue)
        SwapService().validateQuote(q, usdc, tokenAmount, nativeZero, 8453)
        // The approval the executor builds is exact-amount
        // to the router — the amount word is the swap
        // amount, never uint256 max.
        val approveHex = Hex.bytesToHex(
            Erc20.approveData(q.approvalAddress!!, q.fromAmount),
        )
        assertTrue(approveHex.contains(KyberClient.ROUTER.removePrefix("0x").lowercase()))
        assertTrue(approveHex.endsWith(tokenAmount.toString(16).padStart(64, '0')))
        assertFalse(approveHex.contains("f".repeat(64)))
    }

    @Test
    fun unrequestedExtraFeeRefusesTheQuote() {
        val e = assertThrows(IllegalStateException::class.java) {
            parseNative(
                summary = summary(
                    extraFee = """{"feeAmount":"100","chargeFeeBy":"currency_in",""" +
                        """"isInBps":false,"feeReceiver":"0x70997970C51812dc3A010C7d01b50e0d17dc79C8"}""",
                ),
            )
        }
        assertTrue(e.message!!.contains("extra fee"))
    }

    @Test
    fun routerMismatchBetweenRouteAndBuildRefuses() {
        assertThrows(IllegalStateException::class.java) {
            parseNative(
                build = build(router = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"),
            )
        }
    }

    @Test
    fun tokenOrAmountMismatchRefuses() {
        assertThrows(IllegalStateException::class.java) {
            parseNative(summary = summary(tokenOut = weth.lowercase()))
        }
        assertThrows(IllegalStateException::class.java) {
            parseNative(summary = summary(amountIn = "1"))
        }
    }

    @Test
    fun kyberRouterRefusedOnUnevidencedChain() {
        // Sei (1329): no Kyber evidence, no LI.FI evidence —
        // the router is refused there like everything else.
        val q = parseNative(chainId = 1329)
        assertThrows(com.bawa.wallet.send.SendBlockedException::class.java) {
            SwapService().validateQuote(q, nativeZero, amount, usdc, 1329)
        }
        assertFalse(KyberClient.supportsChain(1329))
        assertFalse(SpenderPolicy.isKnownSpender(1329, KyberClient.ROUTER))
    }

    @Test
    fun clientAndPolicyEvidencedChainsAreInLockstep() {
        // The client queries exactly the chains the policy
        // admits the router on — neither side can drift.
        assertEquals(
            KyberClient.CHAIN_SLUGS.keys,
            SpenderPolicy.KYBER_EVIDENCED_CHAINS,
        )
        for (chainId in SpenderPolicy.KYBER_EVIDENCED_CHAINS) {
            assertEquals(
                SpenderPolicy.Result.Allowed,
                SpenderPolicy.check(chainId, KyberClient.ROUTER, KyberClient.ROUTER),
            )
            assertEquals(
                "KyberSwap Router",
                SpenderPolicy.nameFor(chainId, KyberClient.ROUTER),
            )
        }
    }

    @Test
    fun slippageBpsNeverClamps() {
        assertEquals(50, KyberClient.slippageBps(0.005))
        assertEquals(2000, KyberClient.slippageBps(0.20))
        assertNull(KyberClient.slippageBps(0.25))
        assertNull(KyberClient.slippageBps(0.0))
        assertNull(KyberClient.slippageBps(Double.NaN))
    }

    @Test
    fun nativeFormsMapToKyberSentinel() {
        assertEquals(KyberClient.NATIVE_SENTINEL, KyberClient.kyberToken(nativeZero))
        assertEquals(
            KyberClient.NATIVE_SENTINEL,
            KyberClient.kyberToken("0xEeeeeEeeeEeEeeEeEeEeeEEEeeeeEeeeeeeeEEeE"),
        )
        assertEquals(usdc, KyberClient.kyberToken(usdc))
    }

    // ---- merge / fallback discipline ------------------------------

    private fun quote(id: String, toUsd: String, gasUsd: String?) =
        parseNative().copy(
            id = id,
            toAmountUsd = BigDecimal(toUsd),
            gasCostUsd = gasUsd?.let { BigDecimal(it) },
        )

    @Test
    fun mergeRanksBothSourcesNetOfGas() {
        val lifi = quote("lifi", "100.00", "2.00") // net 98
        val kyber = quote("kyber", "99.50", "0.10") // net 99.40
        val merged = SwapRouteSources.merge(
            Result.success(listOf(lifi)),
            Result.success(listOf(kyber)),
        )
        assertEquals(listOf("kyber", "lifi"), merged.map { it.id })
    }

    @Test
    fun oneSourceDownSurvivorStillQuotes() {
        val kyber = quote("kyber", "99.50", "0.10")
        // LI.FI 429 (the probed failure) — Kyber answers.
        val merged = SwapRouteSources.merge(
            Result.failure(IllegalStateException("LI.FI HTTP 429: Rate limit exceeded")),
            Result.success(listOf(kyber)),
        )
        assertEquals(listOf("kyber"), merged.map { it.id })
        // Kyber down — LI.FI answers, unchanged.
        val lifi = quote("lifi", "100.00", "2.00")
        assertEquals(
            listOf("lifi"),
            SwapRouteSources.merge(
                Result.success(listOf(lifi)),
                Result.failure(IllegalStateException("KyberSwap HTTP 429")),
            ).map { it.id },
        )
        // No Kyber on this chain at all.
        assertEquals(
            listOf("lifi"),
            SwapRouteSources.merge(Result.success(listOf(lifi)), null).map { it.id },
        )
    }

    @Test
    fun bothSourcesDownRethrowsLifiWithKyberSuppressed() {
        val lifiFailure = IllegalStateException("LI.FI HTTP 429")
        val kyberFailure = IllegalStateException("KyberSwap HTTP 500")
        val e = assertThrows(IllegalStateException::class.java) {
            SwapRouteSources.merge(
                Result.failure(lifiFailure),
                Result.failure(kyberFailure),
            )
        }
        assertEquals("LI.FI HTTP 429", e.message)
        assertEquals(listOf(kyberFailure), e.suppressed.toList())
    }

    @Test
    fun rankAndCapIsNetOfGasAndUnknownNetNeverBest() {
        val grossBest = quote("gross", "100.00", "2.00")
        val netBest = quote("net", "99.50", "0.10")
        val unknown = quote("unknown", "500.00", null)
        val ranked = RouteSelectionPolicy.rankAndCap(
            listOf(unknown, grossBest, netBest),
        )
        assertEquals(listOf("net", "gross", "unknown"), ranked.map { it.id })
        assertEquals("net", NetOfGasRanking.best(ranked)?.id)
    }
}
