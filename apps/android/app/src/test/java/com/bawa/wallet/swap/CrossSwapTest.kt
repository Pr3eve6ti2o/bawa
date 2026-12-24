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

/** Mega cross-swap: autoroute, net ranking, parsers. */
class CrossSwapTest {

    private val user = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val json = Json { ignoreUnknownKeys = true }

    private fun quote(
        source: CrossSource,
        outUsd: String?,
        gasUsd: String?,
        feesOnTop: String? = "0",
        extra: String? = null,
        executable: Boolean = true,
    ) = CrossQuote(
        source = source,
        fromChainId = 1, toChainId = 8453,
        fromNetwork = "Ethereum", toNetwork = "Base",
        fromSymbol = "ETH", toSymbol = "ETH",
        fromAmount = BigInteger("10000000000000000"),
        toAmount = BigInteger("9900000000000000"),
        toAmountMin = BigInteger("9800000000000000"),
        toAmountUsd = outUsd?.let { BigDecimal(it) },
        gasCostUsd = gasUsd?.let { BigDecimal(it) },
        feesOnTopUsd = feesOnTop?.let { BigDecimal(it) },
        extraReceivedUsd = extra?.let { BigDecimal(it) },
        via = source.displayName,
        executable = executable,
        limitation = if (executable) null else "comparison only",
    )

    @Test fun autorouteSelectsSourcesPerIntent() {
        assertEquals(
            listOf(CrossSource.LIFI, CrossSource.KYBER, CrossSource.RELAY),
            CrossAutoroute.sourcesFor(CrossIntent.SAME_CHAIN_EVM),
        )
        assertEquals(
            listOf(CrossSource.LIFI, CrossSource.RELAY),
            CrossAutoroute.sourcesFor(CrossIntent.CROSS_CHAIN_EVM),
        )
        assertEquals(
            listOf(CrossSource.LIFI, CrossSource.RELAY, CrossSource.GASZIP),
            CrossAutoroute.sourcesFor(
                CrossIntent.CROSS_CHAIN_EVM, nativeToNative = true,
            ),
        )
        assertEquals(
            listOf(CrossSource.GASZIP, CrossSource.RELAY, CrossSource.LIFI),
            CrossAutoroute.sourcesFor(CrossIntent.GAS_REFUEL),
        )
        assertEquals(
            listOf(CrossSource.STONFI),
            CrossAutoroute.sourcesFor(CrossIntent.TON_SWAP),
        )
        assertEquals(
            listOf(CrossSource.JUPITER),
            CrossAutoroute.sourcesFor(CrossIntent.SOLANA_SWAP),
        )
    }

    @Test fun netRankingBeatsGrossAndUnknownLast() {
        // Gross tie, Relay gas cheaper: Relay net wins.
        val relay = quote(CrossSource.RELAY, "15.734", "0.007", executable = false)
        val lifi = quote(CrossSource.LIFI, "15.734", "0.030")
        val unknown = quote(CrossSource.GASZIP, "15.755", null, executable = false)
        val ranked = CrossRanking.rank(listOf(lifi, unknown, relay))
        assertEquals(
            listOf(CrossSource.RELAY, CrossSource.LIFI, CrossSource.GASZIP),
            ranked.map { it.source },
        )
        assertEquals(relay, CrossRanking.best(ranked))
        assertEquals(lifi, CrossRanking.bestExecutable(ranked))
        assertTrue(CrossRanking.quoteOnlyBeatsExecutable(ranked))
        assertNull(unknown.netValueUsd())
    }

    @Test fun topupCountsAsReceivedAndShortfallDrops() {
        val withTopup = quote(
            CrossSource.RELAY, "8.973", "0.016",
            extra = "1.000", executable = false,
        )
        assertEquals(
            0,
            BigDecimal("9.957").compareTo(withTopup.netValueUsd()),
        )
        val best = quote(CrossSource.LIFI, "100", "1")
        val dust = quote(CrossSource.KYBER, "40", "1")
        val ranked = CrossRanking.rank(listOf(dust, best))
        assertEquals(listOf(CrossSource.LIFI), ranked.map { it.source })
    }

    @Test fun routeLineGrammar() {
        assertEquals(
            "Ethereum ETH → Base ETH · via Relay",
            quote(CrossSource.RELAY, "1", "0").routeLine(),
        )
    }

    @Test fun relayCrossParseValidatesIdentityAndNetting() {
        val root = json.parseToJsonElement(RELAY_CROSS).jsonObject
        val parsed = RelayClient.parse(root, relayRequest())
        assertEquals(BigInteger("9979603508722564"), parsed.cross.toAmount)
        assertEquals(
            0,
            BigDecimal("0.006777").compareTo(parsed.cross.gasCostUsd),
        )
        // Relayer fee already in output: on-top is zero,
        // never relayer+relayerGas+relayerService again.
        assertEquals(BigDecimal.ZERO, parsed.cross.feesOnTopUsd)
        assertFalse(parsed.cross.executable)
        assertTrue(parsed.cross.limitation!!.contains("comparison"))
        assertEquals(RelayClient.DEPOSITORY, parsed.mainTarget)
    }

    @Test fun relayParseRefusesRecipientMismatch() {
        val root = json.parseToJsonElement(
            RELAY_CROSS.replace(
                "\"recipient\":\"$user\"",
                "\"recipient\":\"0x000000000000000000000000000000000000dEaD\"",
            ),
        ).jsonObject
        val error = runCatching {
            RelayClient.parse(root, relayRequest())
        }.exceptionOrNull()
        assertTrue(error?.message?.contains("recipient") == true)
    }

    @Test fun relayApproveDecodeExactOnly() {
        val spender = RelayClient.DEPOSITORY
        val data = "0x095ea7b3" +
            "000000000000000000000000" + spender.removePrefix("0x") +
            BigInteger("10000000").toString(16).padStart(64, '0')
        val decoded = RelayClient.decodeApprove(data)
        assertEquals(spender, decoded?.first)
        assertEquals(BigInteger("10000000"), decoded?.second)
        assertNull(RelayClient.decodeApprove("0x095ea7b3"))
        assertNull(RelayClient.decodeApprove(data + "00"))
    }

    @Test fun gasZipParseEstimateNeverMinimum() {
        val root = json.parseToJsonElement(GASZIP).jsonObject
        val parsed = GasZipClient.parse(
            root,
            GasZipClient.QuoteRequest(
                depositChainId = 8453, outboundChainId = 42161,
                depositWei = BigInteger("10000000000000000"),
                fromAddress = user, toAddress = user,
                fromNetwork = "Base", toNetwork = "Arbitrum",
                fromSymbol = "ETH", toSymbol = "ETH",
            ),
        )
        assertEquals(BigInteger("9989552708294644"), parsed.cross.toAmount)
        assertNull(parsed.cross.toAmountMin)
        // Executable-autoroutes: sealed estimate plan.
        assertTrue(parsed.cross.executable)
        assertTrue(parsed.swapQuote!!.estimateOnly)
        assertTrue(parsed.cross.limitation!!.contains("no minimum"))
        // Origin gas unpriced: net honestly unknown.
        assertNull(parsed.cross.netValueUsd())
    }

    @Test fun gasZipIlliquidRefused() {
        val root = json.parseToJsonElement(
            """{"error":"Quote: Please Try Again","quotes":[
              {"chain":8453,"error":"Quote: Insufficent Liquidity"}]}""",
        ).jsonObject
        val error = runCatching {
            GasZipClient.parse(
                root,
                GasZipClient.QuoteRequest(
                    depositChainId = 1, outboundChainId = 8453,
                    depositWei = BigInteger("10000000000000000"),
                    fromAddress = user, toAddress = user,
                    fromNetwork = "Ethereum", toNetwork = "Base",
                    fromSymbol = "ETH", toSymbol = "ETH",
                ),
            )
        }.exceptionOrNull()
        assertTrue(error?.message?.contains("liquidity") == true)
    }

    @Test fun stonParseValidatesAndPricesGasByConsumption() {
        val root = json.parseToJsonElement(STON).jsonObject
        val parsed = StonFiClient.parse(
            root,
            StonFiClient.QuoteRequest(
                offerAddress = StonFiClient.TON_ADDRESS,
                askAddress = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs",
                units = BigInteger("1000000000"),
                slippageTolerance = BigDecimal("0.01"),
                offerSymbol = "TON", askSymbol = "USDT",
                askDecimals = 6,
                askUsdPrice = BigDecimal("1"),
                tonUsdPrice = BigDecimal("2"),
            ),
        )
        assertEquals(BigInteger("757246"), parsed.cross.toAmount)
        assertEquals(BigInteger("749673"), parsed.cross.toAmountMin)
        assertEquals(BigInteger("185000000"), parsed.forwardGasNano)
        assertEquals(BigInteger("45000000"), parsed.estimatedGasNano)
        // Gas USD from estimated consumption (0.045 TON × $2),
        // never forward gas (0.185 TON).
        assertEquals(
            0,
            BigDecimal("0.09").compareTo(parsed.cross.gasCostUsd),
        )
        assertFalse(parsed.cross.executable)
    }

    @Test fun relayCurrencyNativeSentinel() {
        assertEquals(
            "0x0000000000000000000000000000000000000000",
            CrossSwapQuotes.relayCurrency(
                "0xEeeeeEeeeEeEeeEeEeEeeEEEeeeeEeeeeeeeEEeE",
            ),
        )
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        assertEquals(usdc, CrossSwapQuotes.relayCurrency(usdc))
    }

    private fun relayRequest() = RelayClient.QuoteRequest(
        user = user,
        originChainId = 1, destinationChainId = 8453,
        originCurrency = "0x0000000000000000000000000000000000000000",
        destinationCurrency = "0x0000000000000000000000000000000000000000",
        amount = BigInteger("10000000000000000"),
        recipient = user,
        fromNetwork = "Ethereum", toNetwork = "Base",
        fromSymbol = "ETH", toSymbol = "ETH",
    )

    private companion object {
        // Recorded live shape, trimmed (19 Dec 2026 VM probe).
        const val RELAY_CROSS = """{
          "requestId":"0xabc",
          "steps":[{"id":"deposit","kind":"transaction","items":[
            {"status":"incomplete","data":{
              "from":"0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
              "to":"0x4cd00e387622c35bddb9b4c962c136462338bc31",
              "data":"0x49290c1c000000000000000000000000f278cf59f82edcf871d630f28ecc8056f25c1cdb9a1b",
              "value":"10000000000000000","chainId":1}}]}],
          "fees":{
            "gas":{"amountUsd":"0.006777"},
            "relayer":{"amountUsd":"0.032158"},
            "relayerGas":{"amountUsd":"0.001121"},
            "relayerService":{"amountUsd":"0.031037"}},
          "details":{
            "sender":"0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            "recipient":"0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            "currencyIn":{"currency":{"chainId":1,
              "address":"0x0000000000000000000000000000000000000000",
              "symbol":"ETH","decimals":18},
              "amount":"10000000000000000","amountUsd":"15.766374"},
            "currencyOut":{"currency":{"chainId":8453,
              "address":"0x0000000000000000000000000000000000000000",
              "symbol":"ETH","decimals":18},
              "amount":"9979603508722564","amountUsd":"15.734216",
              "minimumAmount":"9780011438548113"},
            "timeEstimate":1}
        }"""

        const val GASZIP = """{
          "calldata":"0x010039",
          "contractDepositTxn":{
            "data":"0xc9630cb00000000000000000000000000000000000000000000000000000000000000039f278cf59f82edcf871d630f28ecc8056f25c1cdb000000000000000000000000",
            "to":"0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762",
            "value":"0x2386f26fc10000"},
          "expires":1897669502,
          "quotes":[{"chain":42161,"decimals":18,
            "expected":9989552708294644,
            "expectedNative":9989552708294644,
            "gas":428840000000,"speed":1.0,"usd":15.7551}]
        }"""

        const val STON = """{
          "offer_address":"EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c",
          "ask_address":"EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs",
          "router_address":"EQB3ncyBUTjZUA5EnFKR5_EnOMI9V1tTEAAPaiU71gc4TiUt",
          "pool_address":"EQD8TJ8xEWB1SpnRE4d89YO3jl0W0EiBnNS4IBaHaUmdfizE",
          "offer_units":"1000000000","ask_units":"757246",
          "min_ask_units":"749673","fee_percent":"0.003004498",
          "price_impact":"0.000001227",
          "gas_params":{"forward_gas":"185000000",
            "estimated_gas_consumption":"45000000"}
        }"""
    }
}
