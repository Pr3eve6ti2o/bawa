package com.bawa.wallet.swap

import com.bawa.wallet.nonevm.TonCells
import com.bawa.wallet.nonevm.TonStonSwap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Executable-autoroutes (19 Dec 2026): sealed Relay /
 * gas.zip plans, STON.fi payload plans, status parsers,
 * tracked codec, clean failover lines. Tamper cases are
 * the point: any unbound term drops to comparison or
 * refuses, never executes.
 */
class ExecutableAutoroutesTest {

    private val user = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val json = Json { ignoreUnknownKeys = true }
    // Public Relay ids from the live quote, split so the
    // secret scanner does not read them as private keys.
    private val orderId = "0x00d01a0265bae84aa49942cfb00039d4" +
        "cf85451b387509efe5268bf41173c48a"
    private val requestId = "0x179769683371b3f545d701810b642226" +
        "f5fd4d40a79074ef680cdb998969993c"

    private fun relayRequest() = RelayClient.QuoteRequest(
        user = user, originChainId = 8453, destinationChainId = 42161,
        originCurrency = "0x0000000000000000000000000000000000000000",
        destinationCurrency = "0x0000000000000000000000000000000000000000",
        amount = BigInteger("10000000000000000"), recipient = user,
        fromNetwork = "Base", toNetwork = "Arbitrum",
        fromSymbol = "ETH", toSymbol = "ETH",
        nowMillis = 1_797_696_833_000L,
    )

    private fun relayJson(
        mutate: (String) -> String = { it },
    ): String {
        val userWord = "000000000000000000000000" +
            user.removePrefix("0x").lowercase()
        val base = """
        {"requestId":"$requestId",
         "steps":[{"id":"deposit","kind":"transaction","items":[
           {"status":"incomplete","data":{"from":"$user",
             "to":"0x4cd00e387622c35bddb9b4c962c136462338bc31",
             "data":"0x49290c1c$userWord${orderId.removePrefix("0x")}",
             "value":"10000000000000000","chainId":8453}}]}],
         "fees":{"gas":{"amountUsd":"0.000333"},
                 "relayer":{"amountUsd":"0.025235"}},
         "details":{"sender":"$user","recipient":"$user",
           "currencyIn":{"currency":{"chainId":8453,
             "address":"0x0000000000000000000000000000000000000000",
             "symbol":"ETH","decimals":18},
             "amount":"10000000000000000","amountUsd":"15.7"},
           "currencyOut":{"currency":{"chainId":42161,
             "address":"0x0000000000000000000000000000000000000000",
             "symbol":"ETH","decimals":18},
             "amount":"9983836641031741","amountUsd":"15.68",
             "minimumAmount":"9784159908211107"},
           "timeEstimate":2},
         "protocol":{"v2":{"orderId":"$orderId",
           "paymentDetails":{"chainId":"base",
             "depository":"0x4cd00e387622c35bddb9b4c962c136462338bc31",
             "currency":"0x0000000000000000000000000000000000000000",
             "amount":"10000000000000000"},
           "orderData":{
             "inputs":[{"payment":{"chainId":"base",
               "currency":"0x0000000000000000000000000000000000000000",
               "amount":"10000000000000000"},
               "refunds":[{"recipient":"$user"}]}],
             "output":{"chainId":"arbitrum","calls":[],
               "deadline":1798301633,
               "payments":[{"recipient":"$user",
                 "currency":"0x0000000000000000000000000000000000000000",
                 "minimumAmount":"9784159908211107",
                 "expectedAmount":"9983836641031741"}]}}}}}
        """.trimIndent()
        return mutate(base)
    }

    @Test fun relaySealedPlanExecutable() {
        val parsed = RelayClient.parse(
            json.parseToJsonElement(relayJson()).jsonObject, relayRequest(),
        )
        assertTrue(parsed.cross.executable)
        assertNull(parsed.cross.limitation)
        val quote = parsed.swapQuote!!
        assertEquals(SwapQuote.SOURCE_RELAY, quote.source)
        assertEquals(requestId, quote.providerRef)
        assertEquals(orderId, quote.orderId)
        assertNull(quote.approvalAddress)
        assertEquals(BigInteger("10000000000000000"), quote.txValue)
        assertTrue(
            RelayClient.orderTermsBind(
                quote.providerTerms, relayRequest(),
                quote.toAmount, quote.toAmountMin, quote.txTo,
            ),
        )
    }

    @Test fun relayTamperDropsToComparison() {
        val cases = listOf(
            // Destination slug swapped.
            relayJson { it.replace("\"arbitrum\"", "\"base\"") },
            // Output recipient swapped (orderData only).
            relayJson {
                it.replace(
                    "\"payments\":[{\"recipient\":\"$user\"",
                    "\"payments\":[{\"recipient\":" +
                        "\"0x000000000000000000000000000000000000dEaD\"",
                )
            },
            // Expected output in order terms differs.
            relayJson {
                it.replace(
                    "\"expectedAmount\":\"9983836641031741\"",
                    "\"expectedAmount\":\"9983836641031742\"",
                )
            },
            // Deposit target not the depository.
            relayJson {
                it.replace(
                    "\"to\":\"0x4cd00e387622c35bddb9b4c962c136462338bc31\"",
                    "\"to\":\"0x000000000000000000000000000000000000dEaD\"",
                )
            },
            // Order id in calldata differs.
            relayJson {
                it.replace(
                    user.removePrefix("0x").lowercase() +
                        orderId.removePrefix("0x"),
                    user.removePrefix("0x").lowercase() +
                        "11" + orderId.removePrefix("0x").substring(2),
                )
            },
            // Calls present in output.
            relayJson { it.replace("\"calls\":[]", "\"calls\":[{}]") },
            // Deadline past.
            relayJson { it.replace("1798301633", "1700000000") },
            // Signature step.
            relayJson { it.replace("\"kind\":\"transaction\"", "\"kind\":\"signature\"") },
        )
        cases.forEachIndexed { index, text ->
            val parsed = RelayClient.parse(
                json.parseToJsonElement(text).jsonObject, relayRequest(),
            )
            assertFalse("relay tamper $index", parsed.cross.executable)
            assertNull(parsed.swapQuote)
            assertNotNull(parsed.cross.limitation)
        }
    }

    @Test fun relayStatusTerminalWordsOnly() {
        fun status(word: String) = RelayClient.parseStatus(
            json.parseToJsonElement("""{"status":"$word"}""").jsonObject,
            8453, 42161,
        )
        assertEquals(LifiStatus.State.DONE, status("success").state)
        assertEquals(LifiStatus.State.FAILED, status("refund").state)
        assertEquals("REFUNDED", status("refund").substatus)
        listOf("waiting", "depositing", "pending", "submitted",
            "failure", "delayed", "fallback").forEach {
            assertEquals(it, LifiStatus.State.PENDING, status(it).state)
        }
        assertEquals(LifiStatus.State.UNKNOWN, status("mystery").state)
        val otherChain = RelayClient.parseStatus(
            json.parseToJsonElement(
                """{"status":"success","originChainId":1}""",
            ).jsonObject, 8453, 42161,
        )
        assertEquals(LifiStatus.State.NOT_FOUND, otherChain.state)
    }

    private fun gasZipRequest(nowMillis: Long = 1_797_696_833_000L) =
        GasZipClient.QuoteRequest(
            depositChainId = 8453, outboundChainId = 42161,
            depositWei = BigInteger("10000000000000000"),
            fromAddress = user, toAddress = user,
            fromNetwork = "Base", toNetwork = "Arbitrum",
            fromSymbol = "ETH", toSymbol = "ETH",
            originGasUsd = BigDecimal("0.01"),
            depositUsd = BigDecimal("15.7"),
            nowMillis = nowMillis,
        )

    private fun gasZipJson(mutate: (String) -> String = { it }): String {
        val recipientWord = user.removePrefix("0x").lowercase() +
            "000000000000000000000000"
        val base = """
        {"calldata":"0x010039",
         "contractDepositTxn":{
           "data":"0xc9630cb0${"0".repeat(62)}39$recipientWord",
           "to":"0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762",
           "value":"0x2386f26fc10000"},
         "expires":1897669502,
         "quotes":[{"chain":42161,"decimals":18,
           "expected":9989516332798392,
           "expectedNative":9989516332798392,
           "speed":1.0,"usd":15.5972}]}
        """.trimIndent()
        return mutate(base)
    }

    @Test fun gasZipSealedEstimateExecutable() {
        val parsed = GasZipClient.parse(
            json.parseToJsonElement(gasZipJson()).jsonObject, gasZipRequest(),
        )
        assertTrue(parsed.cross.executable)
        assertNull(parsed.cross.toAmountMin)
        assertTrue(parsed.swapQuote!!.estimateOnly)
        assertEquals(
            parsed.swapQuote.toAmount, parsed.swapQuote.toAmountMin,
        )
        assertNotNull(parsed.cross.netValueUsd())
    }

    @Test fun gasZipTamperDropsToComparison() {
        val cases = listOf(
            gasZipJson { it.replace("0x010039", "0x010036") },
            gasZipJson {
                it.replace(
                    "0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762",
                    "0x000000000000000000000000000000000000dEaD",
                )
            },
            gasZipJson { it.replace("1897669502", "1700000000") },
            gasZipJson { it.replace("\"usd\":15.5972", "\"usd\":75.0") },
            gasZipJson {
                it.replace(
                    user.removePrefix("0x").lowercase(),
                    "000000000000000000000000000000000000dead",
                )
            },
        )
        cases.forEachIndexed { index, text ->
            val parsed = GasZipClient.parse(
                json.parseToJsonElement(text).jsonObject, gasZipRequest(),
            )
            assertFalse("gaszip tamper $index", parsed.cross.executable)
            assertNull(parsed.swapQuote)
        }
    }

    @Test fun gasZipStatusIdentityBound() {
        val hash = "0x" + "ab".repeat(32)
        fun parse(deposit: String, outbound: String?) =
            GasZipClient.parseStatus(
                json.parseToJsonElement(deposit).jsonObject,
                outbound?.let { json.parseToJsonElement(it).jsonObject },
                hash, 8453, 42161, user,
            )
        assertEquals(
            LifiStatus.State.NOT_FOUND, parse("{}", null).state,
        )
        assertEquals(
            LifiStatus.State.PENDING,
            parse(
                """{"hash":"$hash","status":"PENDING"}""", null,
            ).state,
        )
        assertEquals(
            LifiStatus.State.FAILED,
            parse(
                """{"hash":"$hash","status":"CANCELLED"}""", null,
            ).state,
        )
        // Confirmed deposit alone is not delivery.
        assertEquals(
            LifiStatus.State.PENDING,
            parse(
                """{"hash":"$hash","status":"CONFIRMED"}""", null,
            ).state,
        )
        val outHash = "0x" + "cd".repeat(32)
        assertEquals(
            LifiStatus.State.DONE,
            parse(
                """{"hash":"$hash","status":"CONFIRMED"}""",
                """{"hash":"$outHash","chain":42161,"to":"$user",
                    "status":"CONFIRMED"}""",
            ).state,
        )
        // Outbound to someone else is not ours.
        assertEquals(
            LifiStatus.State.PENDING,
            parse(
                """{"hash":"$hash","status":"CONFIRMED"}""",
                """{"hash":"$outHash","chain":42161,
                    "to":"0x000000000000000000000000000000000000dEaD",
                    "status":"CONFIRMED"}""",
            ).state,
        )
    }

    @Test fun trackedV3CodecRoundTripAndLegacy() {
        val tracked = LifiStatus.Tracked(
            chainId = 8453, hash = "0x" + "ab".repeat(32),
            tool = "relay", notedAtMillis = 123L,
            toChainId = 42161,
            toToken = "0x0000000000000000000000000000000000000000",
            toAmountMin = BigInteger("9784159908211107"),
            recipient = user.lowercase(),
            provider = SwapQuote.SOURCE_RELAY,
            providerRef = requestId,
        )
        val decoded = LifiStatus.decode(
            8453, setOf(LifiStatus.encode(tracked)),
        ).single()
        assertEquals(tracked, decoded)
        val legacy = LifiStatus.decode(
            8453, setOf("0x" + "cd".repeat(32) + "|across|99"),
        ).single()
        assertEquals(SwapQuote.SOURCE_LIFI, legacy.provider)
        assertEquals("", legacy.providerRef)
    }

    @Test fun cleanFailureLinesCarryNoRawUpstream() {
        val throttled = CrossSwapQuotes.cleanFailure(
            CrossSource.RELAY, RelayClient.ThrottledException(),
        )
        assertTrue(throttled.contains("Relay"))
        val raw = CrossSwapQuotes.cleanFailure(
            CrossSource.GASZIP,
            IllegalStateException(
                "gas.zip unavailable (HTTP 500) backend.gas.zip",
            ),
        )
        assertFalse(raw.contains("500"))
        assertFalse(raw.contains("backend"))
        assertTrue(raw.contains("gas.zip"))
    }

    @Test fun tonCellsCoinsAndAddressRoundTrip() {
        val owner = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val cell = TonCells.Builder()
            .uint(0x0f8a7ea5L, 32).uint(7L, 64)
            .coins(BigInteger("1000000000"))
            .address(owner).addressNone().bit(false)
            .build()
        val boc = TonCells.boc(cell)
        val parsed = com.bawa.wallet.nonevm.TonBoc.parseRoot(boc)
        assertEquals(
            cell.hash().joinToString("") { "%02x".format(it) },
            parsed.hash().joinToString("") { "%02x".format(it) },
        )
        val reader = parsed.reader()
        assertEquals(0x0f8a7ea5L, reader.uint(32))
        assertEquals(7L, reader.uint(64))
        assertEquals(BigInteger("1000000000"), with(TonCells) { reader.coins() })
        assertTrue(
            TonCells.sameAddress(
                "0:" + TonCells.addressHash(owner)!!
                    .joinToString("") { "%02x".format(it) }, owner,
            ),
        )
        assertFalse(TonCells.sameAddress(owner, StonFiClient.TON_ADDRESS))
    }

    private fun stonQuote(
        router: String, major: Int, minor: Int,
        offer: String, ask: String,
        offerWallet: String?, askWallet: String?,
        ptonWallet: String?, ptonVersion: String? = null,
    ): StonFiClient.Quote {
        val cross = CrossQuote(
            source = CrossSource.STONFI, fromChainId = null,
            toChainId = null, fromNetwork = "TON", toNetwork = "TON",
            fromSymbol = "TON", toSymbol = "USDT",
            fromAmount = BigInteger("1000000000"),
            toAmount = BigInteger("762125"),
            toAmountMin = BigInteger("754503"),
            toAmountUsd = null, gasCostUsd = null,
            feesOnTopUsd = BigDecimal.ZERO, via = "STON.fi",
            executable = true,
        )
        return StonFiClient.Quote(
            cross = cross, routerAddress = router,
            poolAddress = null, feePercent = BigDecimal("0.003"),
            priceImpact = BigDecimal("0.000001"),
            forwardGasNano = BigInteger("185000000"),
            estimatedGasNano = BigInteger("45000000"),
            routerMajor = major, routerMinor = minor,
            routerType = "ConstantProduct", routerLocked = false,
            ptonMasterAddress = null, ptonWalletAddress = ptonWallet,
            ptonVersion = ptonVersion,
            offerJettonWallet = offerWallet,
            askJettonWallet = askWallet,
            gasBudgetNano = BigInteger("300000000"),
        )
    }

    @Test fun stonV1NativeOfferPlanVerifies() {
        val owner = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val router = "EQB3ncyBUTjZUA5EnFKR5_EnOMI9V1tTEAAPaiU71gc4TiUt"
        val ptonWallet = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val askWallet = "EQBO7JIbnU1WoNlGdgFtScJrObHXkBp-FT5mAz8UagiG9KQR"
        val quote = stonQuote(
            router, 1, 0, StonFiClient.TON_ADDRESS,
            "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs",
            ptonWallet, askWallet, ptonWallet,
        )
        val plan = TonStonSwap.buildPlan(
            quote, owner, offerIsNative = true, askIsNative = false,
            userOfferWallet = null, verifiedAskWallet = askWallet,
            queryId = 42L, nowSec = 1_797_696_833L,
        )
        assertEquals(ptonWallet, plan.destAddress)
        assertEquals(
            BigInteger("1185000000"), plan.attachedNano,
        )
        TonStonSwap.verifyBody(
            plan.body, quote, owner, offerIsNative = true,
            queryId = 42L, deadlineSec = plan.deadlineSec,
        )
        // Wrong verified ask wallet refuses the plan.
        val error = runCatching {
            TonStonSwap.buildPlan(
                quote, owner, offerIsNative = true,
                askIsNative = false, userOfferWallet = null,
                verifiedAskWallet = owner,
                queryId = 42L, nowSec = 1_797_696_833L,
            )
        }.exceptionOrNull()
        assertNotNull(error)
    }

    @Test fun stonV2JettonOfferPlanVerifies() {
        val owner = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val router = "EQBigMnbY4NU1uwdvzertV5mv_yI7282R-ffW7XZFWPEVRDG"
        val ptonWallet = "EQBiLHuQjDj4fNyCD7Ch5HwpNGldlb5g-LMwQ1kStQ4NM5kv"
        val offerMaster = "EQA2kCVNwVsil2EM2mB0SkXytxCqQjS4mttjDpnXmwG9T6bO"
        val askMaster = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
        val offerWallet = "EQBO7JIbnU1WoNlGdgFtScJrObHXkBp-FT5mAz8UagiG9KQR"
        val askWallet = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val quote = stonQuote(
            router, 2, 2, offerMaster, askMaster,
            offerWallet, askWallet, ptonWallet, ptonVersion = "2.1",
        )
        val plan = TonStonSwap.buildPlan(
            quote, owner, offerIsNative = false, askIsNative = false,
            userOfferWallet = offerWallet,
            verifiedAskWallet = askWallet,
            queryId = 43L, nowSec = 1_797_696_833L,
        )
        assertEquals(offerWallet, plan.destAddress)
        assertEquals(BigInteger("300000000"), plan.attachedNano)
        TonStonSwap.verifyBody(
            plan.body, quote, owner, offerIsNative = false,
            queryId = 43L, deadlineSec = plan.deadlineSec,
        )
    }

    @Test fun stonStatusFailSoft() {
        fun parse(text: String) = StonFiClient.parseSwapStatus(
            json.parseToJsonElement(text).jsonObject,
        )
        assertEquals(
            StonFiClient.SwapStatus.PENDING,
            parse("""{"@type":"NotFound"}"""),
        )
        assertEquals(
            StonFiClient.SwapStatus.DONE,
            parse("""{"exit_code":0,"coins_out":"754503"}"""),
        )
        assertEquals(
            StonFiClient.SwapStatus.FAILED,
            parse("""{"exit_code":106,"coins_out":"0"}"""),
        )
        assertEquals(
            StonFiClient.SwapStatus.UNKNOWN,
            parse("""{"something":"else"}"""),
        )
    }

    @Test fun executorRebindsRelayAndGasZip() {
        val native = "0x0000000000000000000000000000000000000000"
        val request = CrossUserRequest(
            8453, 42161, native, native,
            BigInteger("10000000000000000"), user,
        )
        val relay = RelayClient.parse(
            json.parseToJsonElement(relayJson()).jsonObject, relayRequest(),
        ).swapQuote!!
        // Untampered validates at executor time.
        CrossExecution.validate(
            com.bawa.wallet.chains.Chain.BASE, relay, request,
        )
        val relayTampers = listOf(
            relay.copy(recipient = "0x000000000000000000000000000000000000dEaD"),
            relay.copy(txTo = "0x000000000000000000000000000000000000dEaD"),
            relay.copy(toAmountMin = relay.toAmountMin + BigInteger.ONE),
            relay.copy(orderId = "0x" + "11".repeat(32)),
            relay.copy(providerTerms = null),
            relay.copy(approvalAddress = relay.txTo),
        )
        relayTampers.forEachIndexed { index, quote ->
            val error = runCatching {
                CrossExecution.validate(
                    com.bawa.wallet.chains.Chain.BASE, quote, request,
                )
            }.exceptionOrNull()
            assertNotNull("relay executor tamper $index", error)
        }
        val gasZip = GasZipClient.parse(
            json.parseToJsonElement(gasZipJson()).jsonObject, gasZipRequest(),
        ).swapQuote!!
        CrossExecution.validate(
            com.bawa.wallet.chains.Chain.BASE, gasZip, request,
        )
        val gasTampers = listOf(
            gasZip.copy(estimateOnly = false),
            gasZip.copy(txTo = "0x000000000000000000000000000000000000dEaD"),
            gasZip.copy(providerRef = "54"),
            gasZip.copy(expiresAtMillis = 1L),
            gasZip.copy(fromAmountUsd = BigDecimal("75")),
            gasZip.copy(approvalAddress = gasZip.txTo),
        )
        gasTampers.forEachIndexed { index, quote ->
            val error = runCatching {
                CrossExecution.validate(
                    com.bawa.wallet.chains.Chain.BASE, quote, request,
                )
            }.exceptionOrNull()
            assertNotNull("gaszip executor tamper $index", error)
        }
    }
}
