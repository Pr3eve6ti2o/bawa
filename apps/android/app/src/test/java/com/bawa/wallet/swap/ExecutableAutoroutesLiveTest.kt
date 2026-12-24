package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nonevm.TonJettons
import com.bawa.wallet.nonevm.TonStonSwap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Executable-autoroutes LIVE proof — quote-only, test
 * address, nothing signed/broadcast, no real funds.
 * Cross autoroute must return ranked routes with every
 * executable SwapQuote passing CrossExecution.validate;
 * STON.fi must be executable with a locally built plan
 * against the tonapi-verified router ask wallet;
 * Jupiter quote must answer. Source failures (Relay
 * 429 etc.) are printed, not hidden.
 */
class ExecutableAutoroutesLiveTest {

    private val user = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val native = "0x0000000000000000000000000000000000000000"

    @Test fun liveCrossAutorouteExecutable() = runBlocking {
        val result = CrossSwapQuotes.evm(
            fromChainId = 8453, toChainId = 42161,
            fromToken = native, toToken = native,
            fromAmount = BigInteger("10000000000000000"),
            fromAddress = user,
            fromNetwork = "Base", toNetwork = "Arbitrum",
            fromSymbol = "ETH", toSymbol = "ETH",
            fromNativeUsdPrice = BigDecimal("1570"),
            fromAmountUsd = BigDecimal("15.7"),
        )
        result.ranked.forEach {
            println(
                "AUTOROUTE ${it.source} out=${it.toAmount} " +
                    "min=${it.toAmountMin} net=${it.netValueUsd()} " +
                    "exec=${it.executable} limit=${it.limitation}",
            )
        }
        println("AUTOROUTE failures=${result.failures}")
        println(
            "AUTOROUTE executable=" +
                result.executable.map { it.source },
        )
        assertTrue(result.ranked.isNotEmpty())
        assertTrue(result.executable.isNotEmpty())
        val request = CrossUserRequest(
            8453, 42161, native, native,
            BigInteger("10000000000000000"), user,
        )
        result.executable.forEach { quote ->
            CrossExecution.validate(Chain.BASE, quote, request)
            println("AUTOROUTE validated ${quote.source} ${quote.id}")
        }
        Unit
    }

    @Test fun liveSameChainAutorouteExecutable() = runBlocking {
        val result = CrossSwapQuotes.evm(
            fromChainId = 8453, toChainId = 8453,
            fromToken = native,
            toToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
            fromAmount = BigInteger("10000000000000000"),
            fromAddress = user,
            fromNetwork = "Base", toNetwork = "Base",
            fromSymbol = "ETH", toSymbol = "USDC",
        )
        result.ranked.forEach {
            println(
                "SAMECHAIN ${it.source} out=${it.toAmount} " +
                    "net=${it.netValueUsd()} exec=${it.executable} " +
                    "limit=${it.limitation}",
            )
        }
        println("SAMECHAIN failures=${result.failures}")
        assertTrue(result.executable.isNotEmpty())
        Unit
    }

    @Test fun liveStonExecutablePlan() = runBlocking {
        val usdt = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
        val quote = StonFiClient.simulate(
            StonFiClient.QuoteRequest(
                offerAddress = StonFiClient.TON_ADDRESS,
                askAddress = usdt,
                units = BigInteger("1000000000"),
                slippageTolerance = BigDecimal("0.01"),
                offerSymbol = "TON", askSymbol = "USDT",
                askDecimals = 6,
            ),
        )
        println(
            "STON exec=${quote.executable} router=${quote.routerAddress} " +
                "v=${quote.routerMajor}.${quote.routerMinor} " +
                "type=${quote.routerType} locked=${quote.routerLocked} " +
                "askWallet=${quote.askJettonWallet} " +
                "limit=${quote.cross.limitation}",
        )
        assertTrue(quote.executable)
        val verified = TonJettons.balance(quote.routerAddress, usdt)
        println("STON tonapi router wallet=${verified?.walletAddress}")
        assertTrue(verified?.walletAddress != null)
        val owner = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val plan = TonStonSwap.buildPlan(
            quote, owner, offerIsNative = true, askIsNative = false,
            userOfferWallet = null,
            verifiedAskWallet = verified!!.walletAddress,
            queryId = 424242L,
            nowSec = System.currentTimeMillis() / 1000,
        )
        TonStonSwap.verifyBody(
            plan.body, quote, owner, offerIsNative = true,
            queryId = 424242L, deadlineSec = plan.deadlineSec,
        )
        println(
            "STON plan dest=${plan.destAddress} " +
                "attached=${plan.attachedNano} deadline=${plan.deadlineSec}",
        )
        Unit
    }

    @Test fun liveJupiterQuote() = runBlocking {
        val quote = JupiterClient().quote(
            inputMint = "So11111111111111111111111111111111111111112",
            outputMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            amountRaw = BigInteger("100000000"),
            slippageBps = 50,
        )
        println(
            "JUPITER out=${quote.outAmount} min=${quote.minReceived} " +
                "impact=${quote.priceImpactPct} route=${quote.routeLabels}",
        )
        assertTrue(quote.outAmount.signum() > 0)
        assertTrue(quote.minReceived.signum() > 0)
        Unit
    }

    @Test fun liveRelayTokenQuoteValidates() = runBlocking {
        val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val usdcArb = "0xaf88d065e77c8cC2239327C5EDb3A432268e5831"
        val parsed = RelayClient.getQuote(
            RelayClient.QuoteRequest(
                user = user, originChainId = 8453,
                destinationChainId = 42161,
                originCurrency = usdcBase,
                destinationCurrency = usdcArb,
                amount = BigInteger("10000000"), recipient = user,
                fromNetwork = "Base", toNetwork = "Arbitrum",
                fromSymbol = "USDC", toSymbol = "USDC",
                topupGas = true,
            ),
        )
        println(
            "RELAY-TOKEN exec=${parsed.cross.executable} " +
                "limit=${parsed.cross.limitation} " +
                "approve=${parsed.approveSpender}/${parsed.approveAmount} " +
                "extra=${parsed.cross.extraReceivedUsd}",
        )
        assertTrue(parsed.cross.executable)
        CrossExecution.validate(
            Chain.BASE, parsed.swapQuote!!,
            CrossUserRequest(
                8453, 42161, usdcBase, usdcArb,
                BigInteger("10000000"), user,
            ),
        )
        Unit
    }

    @Test fun liveStonV2JettonPlan() = runBlocking {
        val ston = "EQA2kCVNwVsil2EM2mB0SkXytxCqQjS4mttjDpnXmwG9T6bO"
        val usdt = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
        val quote = StonFiClient.simulate(
            StonFiClient.QuoteRequest(
                offerAddress = ston, askAddress = usdt,
                units = BigInteger("1000000000"),
                slippageTolerance = BigDecimal("0.01"),
                offerSymbol = "STON", askSymbol = "USDT",
                askDecimals = 6,
            ),
        )
        println(
            "STON-V2 exec=${quote.executable} router=${quote.routerAddress} " +
                "v=${quote.routerMajor}.${quote.routerMinor} " +
                "limit=${quote.cross.limitation}",
        )
        assertTrue(quote.executable)
        val verified = TonJettons.balance(quote.routerAddress, usdt)
        val owner = "EQARULUYsmJq1RiZ-YiH-IJLcAZUVkVff-KBPwEmmaQGH6aC"
        val plan = TonStonSwap.buildPlan(
            quote, owner, offerIsNative = false, askIsNative = false,
            userOfferWallet = quote.offerJettonWallet,
            verifiedAskWallet = verified!!.walletAddress,
            queryId = 424243L,
            nowSec = System.currentTimeMillis() / 1000,
        )
        TonStonSwap.verifyBody(
            plan.body, quote, owner, offerIsNative = false,
            queryId = 424243L, deadlineSec = plan.deadlineSec,
        )
        println(
            "STON-V2 plan dest=${plan.destAddress} " +
                "attached=${plan.attachedNano}",
        )
        Unit
    }

    @Test fun liveJupiterPrepareBuilds() = runBlocking {
        val client = JupiterClient()
        val quote = client.quote(
            inputMint = "So11111111111111111111111111111111111111112",
            outputMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            amountRaw = BigInteger("100000000"),
            slippageBps = 50,
        )
        // Build-only for a well-known test pubkey; the
        // transaction is never signed or broadcast.
        val built = client.swapTransaction(
            quote, "11111111111111111111111111111111",
        )
        println(
            "JUPITER-BUILD txBytes=" +
                java.util.Base64.getDecoder()
                    .decode(built.transactionBase64).size +
                " lastValid=${built.lastValidBlockHeight}",
        )
        assertTrue(built.transactionBase64.isNotBlank())
        Unit
    }
}
