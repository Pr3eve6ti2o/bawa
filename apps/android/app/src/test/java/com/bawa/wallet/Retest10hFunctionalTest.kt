package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.CustomChainRules
import com.bawa.wallet.chains.Erc20
import com.bawa.wallet.market.TinyPricePolicy
import com.bawa.wallet.qr.ParseResult
import com.bawa.wallet.qr.PaymentLinks
import com.bawa.wallet.qr.PaymentUri
import com.bawa.wallet.qr.PlainDecimal
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.send.SendBlockedException
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.send.SendService
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.AmountEntryState
import com.bawa.wallet.ui.AmountMode
import com.bawa.wallet.ui.CleanErrors
import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatMoney
import com.bawa.wallet.ui.parseAmount
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger

/**
 * RETEST10H functional deepening (16 Dec 2026): random-input
 * robustness (plain-decimal amount grammar, bounded EIP-681
 * values, duplicate query keys, zero-address refusal, custom
 * chain/token validation, absurd price exponents), SA-07 SPL
 * chart semantics/scrub parity, SA-33 Swap ticker scoping,
 * and the error-cleanliness corpus. Compose surfaces are
 * source-pinned; every policy is exercised directly.
 */
class Retest10hFunctionalTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val evm = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val zero = "0x0000000000000000000000000000000000000000"

    // ---- plain-decimal amount grammar ----

    @Test
    fun parseAmountRejectsScientificSignAndUnicodeDigits() {
        // The Kotest property note: "1e3" was accepted as 1000.
        assertNull(parseAmount("1e3", 18))
        assertNull(parseAmount("1E3", 6))
        assertNull(parseAmount("1e1000000", 18))
        assertNull(parseAmount("+1", 18))
        assertNull(parseAmount("-1", 18))
        assertNull(parseAmount("١٢٣", 18)) // Arabic-Indic digits
        assertNull(parseAmount("1_000", 18))
        assertNull(parseAmount("1,000", 18))
        assertNull(parseAmount("NaN", 18))
        assertNull(parseAmount("Infinity", 18))
        assertNull(parseAmount("0x10", 18))
        assertNull(parseAmount("1.2.3", 18))
        assertNull(parseAmount("", 18))
        assertNull(parseAmount(".", 18))
        assertNull(parseAmount("9".repeat(200), 18))
        // Plain shapes still parse exactly.
        assertEquals(BigInteger("1500000"), parseAmount("1.5", 6))
        assertEquals(BigInteger("500000"), parseAmount(".5", 6))
        assertEquals(BigInteger("1000000"), parseAmount("1.", 6))
        assertEquals(BigInteger.ZERO, parseAmount("0.000", 6))
        assertEquals(BigInteger.ONE, parseAmount("0.000001", 6))
        assertNull(parseAmount("0.0000001", 6)) // dust beyond precision
        // Decimals bound: corrupt stored decimals refuse.
        assertNull(parseAmount("1", -1))
        assertNull(parseAmount("1", 37))
        assertNull(parseAmount("1", 100000))
    }

    @Test
    fun plainDecimalGateShape() {
        assertTrue(PlainDecimal.isPlain("0"))
        assertTrue(PlainDecimal.isPlain(" 12.340 "))
        assertFalse(PlainDecimal.isPlain("1e3"))
        assertFalse(PlainDecimal.isPlain("-0"))
        assertFalse(PlainDecimal.isPlain("1 2"))
    }

    @Test
    fun amountEntryFiatLegRejectsScientificAndBadDecimals() {
        val fiat = AmountEntryState(
            fiatText = "1e3",
            mode = AmountMode.FIAT,
            authoritative = AmountMode.FIAT,
        )
        assertNull(
            AmountEntryPolicy.submissionRaw(
                fiat, 18, BigDecimal("2000"), BigDecimal.ONE,
            ),
        )
        val ok = fiat.copy(fiatText = "100")
        assertNull(
            AmountEntryPolicy.submissionRaw(
                ok, 100000, BigDecimal("2000"), BigDecimal.ONE,
            ),
        )
    }

    // ---- payment URIs / links ----

    @Test
    fun eip681ValueBoundedToUint256() {
        val ok = PaymentUri.parse("ethereum:$evm?value=1e18")
        assertTrue(ok is ParseResult.Ok)
        assertEquals(
            BigInteger("1000000000000000000"),
            (ok as ParseResult.Ok).request.amountBaseUnits,
        )
        // Absurd exponent: refused, never expanded.
        assertTrue(
            PaymentUri.parse("ethereum:$evm?value=1e1000000")
                is ParseResult.Fail,
        )
        // Beyond uint256.
        assertTrue(
            PaymentUri.parse("ethereum:$evm?value=1e78")
                is ParseResult.Fail,
        )
        assertTrue(
            PaymentUri.parse("ethereum:$evm?value=-5")
                is ParseResult.Fail,
        )
        assertTrue(
            PaymentUri.parse("ethereum:$evm?value=%2B5")
                is ParseResult.Fail,
        )
    }

    @Test
    fun eip681DuplicateKeysAndZeroAddressRefused() {
        assertTrue(
            PaymentUri.parse("ethereum:$evm?value=1&value=2")
                is ParseResult.Fail,
        )
        assertTrue(PaymentUri.parse(zero) is ParseResult.Fail)
        assertTrue(
            PaymentUri.parse("ethereum:$zero?value=1")
                is ParseResult.Fail,
        )
        assertTrue(
            PaymentUri.parse(
                "ethereum:$evm/transfer?address=$zero&uint256=5",
            ) { _, _ -> 6 } is ParseResult.Fail,
        )
    }

    @Test
    fun receiveAmountPlainOnly() {
        assertNull(PaymentUri.parseAmountToBaseUnits("1e3", 6))
        assertNull(PaymentUri.parseAmountToBaseUnits("1", 100000))
        assertEquals(
            BigInteger("2500000"),
            PaymentUri.parseAmountToBaseUnits("2.5", 6),
        )
    }

    @Test
    fun paymentLinkAmountsPlainOnly() {
        val atom = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
        assertTrue(
            PaymentLinks.parse("cosmos:$atom?amount=1e3")
                is PaymentLinks.Parsed.Fail,
        )
        assertTrue(
            PaymentLinks.parse("cosmos:$atom?amount=1e1000000")
                is PaymentLinks.Parsed.Fail,
        )
        assertTrue(
            PaymentLinks.parse("cosmos:$atom?amount=0")
                is PaymentLinks.Parsed.Fail,
        )
        val ok = PaymentLinks.parse("cosmos:$atom?amount=1.5")
        assertTrue(ok is PaymentLinks.Parsed.Ok)
        assertEquals("1.5", (ok as PaymentLinks.Parsed.Ok).amountText)
        // TON nano: digits only, capped.
        val ton = "EQDOTGWodYYyrTkfGPECR7I9_B1-3BbF6Wzvgp0FIomdcodc"
        assertTrue(
            PaymentLinks.parse("ton://transfer/$ton?amount=%2B5")
                is PaymentLinks.Parsed.Fail,
        )
        assertTrue(
            PaymentLinks.parse("ton://transfer/$ton?amount=250000000")
                is PaymentLinks.Parsed.Ok,
        )
    }

    @Test
    fun scanAmountsPlainPositiveBounded() {
        val btc = "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh"
        assertTrue(
            ScanRouting.classify("bitcoin:$btc?amount=1e-8")
                is ScanRoute.Unsupported,
        )
        val sol = "11111111111111111111111111111111"
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=1e3")
                is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=0")
                is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=0.0000000000000000001")
                is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=1.5")
                is ScanRoute.SolanaPay,
        )
    }

    // ---- zero-address send gate ----

    @Test
    fun nativeSendToZeroAddressBlockedBeforeRpc() {
        val service = SendService { error("RPC must not be reached") }
        val error = assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    chain = Chain.ETHEREUM,
                    from = evm,
                    to = zero,
                    value = BigInteger.ONE,
                )
            }
        }
        assertTrue(error.message!!.contains("zero address"))
        // The refusal renders verbatim through the classifier.
        assertEquals(
            error.message,
            SendErrorPresentation.prepareLine(error.message, "ETH").en(),
        )
    }

    @Test
    fun erc20SendToZeroRecipientBlockedBeforeRpc() {
        // F-01: the prepare target is the contract; the zero
        // RECIPIENT hides in transfer calldata (typed or
        // ENS-resolved — both land here as the same word).
        val service = SendService { error("RPC must not be reached") }
        // Any valid non-zero target stands in for the token
        // contract — the gate reads the calldata, not it.
        val contract = evm
        val error = assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    chain = Chain.ETHEREUM,
                    from = evm,
                    to = contract,
                    value = BigInteger.ZERO,
                    data = Erc20.transferData(zero, BigInteger.ONE),
                )
            }
        }
        assertTrue(error.message!!.contains("zero address"))
        assertEquals(
            error.message,
            SendErrorPresentation.prepareLine(error.message, "ETH").en(),
        )
        // transferFrom's recipient word (word 2) is gated too,
        // and a contract call TO the zero address never
        // prepares. An approve to a real spender is not
        // this gate's business — it reaches RPC (and dies
        // there on the exploding lambda, proving the gate
        // let it through).
        val transferFrom = com.bawa.wallet.chains.Hex.hexToBytes(
            "0x23b872dd" +
                com.bawa.wallet.chains.Hex.addressWord(evm) +
                com.bawa.wallet.chains.Hex.addressWord(zero) +
                com.bawa.wallet.chains.Hex.uintWord(BigInteger.ONE),
        )
        assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    Chain.ETHEREUM, evm, contract,
                    BigInteger.ZERO, transferFrom,
                )
            }
        }
        assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    Chain.ETHEREUM, evm, zero,
                    BigInteger.ZERO, Erc20.transferData(evm, BigInteger.ONE),
                )
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                service.prepare(
                    Chain.ETHEREUM, evm, contract, BigInteger.ZERO,
                    Erc20.approveData(evm, BigInteger.ONE),
                )
            }
        }
        // Send's finishReview zero-checks the resolved
        // recipient before screening/prepare (source pin —
        // Compose surface).
        val send = mainFile("ui/screens/Send.kt")
        assertTrue(send.contains("AddressValidation.isZeroAddress(resolved)"))
    }

    // ---- custom chain validation ----

    private fun validateChain(
        name: String = "Anvil Local",
        rpc: String = "https://rpc.example.com",
        explorer: String = "",
        symbol: String = "ETH",
        decimals: Int = 18,
    ) = CustomChainRules.validate(
        name, "31337", rpc, explorer, symbol,
        Chain.BUILT_INS.map { it.chainId }.toSet(), false, decimals,
    )

    @Test
    fun customChainDecimalsPreservedAndBounded() {
        val ok = validateChain(decimals = 6)
        assertTrue(ok is CustomChainRules.Result.Ok)
        assertEquals(
            6,
            (ok as CustomChainRules.Result.Ok).data.nativeDecimals,
        )
        assertTrue(
            validateChain(decimals = 999)
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain(decimals = -1)
                is CustomChainRules.Result.Error,
        )
    }

    @Test
    fun customChainRejectsUserinfoAndSpoofChars() {
        assertTrue(
            validateChain(rpc = "https://user:pass@rpc.example.com")
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain(explorer = "https://user@scan.example.com")
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain(rpc = "https://rpc.example.com/#frag")
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain(name = "Fake\u202EEthereum")
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain(symbol = "E TH")
                is CustomChainRules.Result.Error,
        )
        assertTrue(
            validateChain() is CustomChainRules.Result.Ok,
        )
    }

    // ---- tiny / absurd prices ----

    @Test
    fun tinyPriceAbsurdExponentNeverExpands() {
        val out = TinyPricePolicy.format(
            BigDecimal("1.234E-1000000"), "$", BigDecimal.ONE,
        )
        assertTrue(out != null && out.length < 30)
        assertTrue(out!!.startsWith("$0.0"))
        assertTrue(out.endsWith("1234"))
        val plain = TinyPricePolicy.format(
            BigDecimal("1.234E-1000000"), "$", BigDecimal.ONE,
            subscript = false,
        )
        assertTrue(plain != null && plain.length < 30)
        // Negative price x negative rate is not a price.
        assertNull(
            TinyPricePolicy.format(
                BigDecimal("-0.000001"), "$", BigDecimal("-88"),
            ),
        )
        // Ordinary tiny prices unchanged.
        assertEquals(
            "$0.0₅3476",
            TinyPricePolicy.format(
                BigDecimal("0.000003476"), "$", BigDecimal.ONE,
            ),
        )
    }

    @Test
    fun absurdFiatFiguresRenderShort() {
        val huge = BigDecimal("1.234E+100000")
        for (out in listOf(
            FiatMoney.formatPrice(huge, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatAmount(huge, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatGrouped(huge, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatCompact(huge, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatCompactSpec(huge, FiatCurrency.USD, BigDecimal.ONE),
        )) {
            assertTrue(out, out.length < 30)
        }
        assertEquals(
            "$1,234.50",
            FiatMoney.formatAmount(
                BigDecimal("1234.5"), FiatCurrency.USD, BigDecimal.ONE,
            ),
        )
    }

    // ---- error cleanliness corpus ----

    @Test
    fun detailsScrubCoversAnyTldProviderAndWeiFigures() {
        val corpus = listOf(
            "failed via rpc.helius.gg:443 out of gas",
            "Blockscout exploded seqno mismatch",
            "LI.FI error 503 insufficient funds",
            "need 1000000000000000000 wei have 5",
            "java.net.ConnectException: Failed to connect to /203.0.113.7:443",
        )
        for (raw in corpus) {
            val out = CleanErrors.details(raw).en()
            assertFalse(out, out.contains("helius"))
            assertFalse(out, out.contains("Blockscout"))
            assertFalse(out, out.contains("503"))
            assertFalse(out, out.contains("1000000000000000000"))
            assertFalse(out, out.contains("203.0.113.7"))
            assertFalse(out, out.contains("Exception"))
        }
        assertTrue(
            CleanErrors.details(corpus[0]).en().contains("out of gas"),
        )
    }

    @Test
    fun rawExceptionTextNotInterpolatedIntoUserLines() {
        // The three verbatim-render paths found by the corpus
        // grep must not interpolate exception messages.
        for (rel in listOf(
            "send/NameServices.kt",
            "engine/XpubImport.kt",
            "chains/CustomChains.kt",
        )) {
            val src = mainFile(rel)
            assertFalse(rel, src.contains("(\${e.message})"))
            assertFalse(rel, src.contains("(\${it.message"))
            assertFalse(rel, src.contains("(\${e.message}"))
        }
        // AddToken: authored-line allowlist, not exception type.
        val addToken = mainFile("ui/screens/AddToken.kt")
        assertTrue(addToken.contains("SOLANA_PREVIEW_AUTHORED"))
        assertFalse(
            addToken.contains("e is IllegalArgumentException && isSolana"),
        )
    }

    // ---- F-02..F-06 (Phase 2 fix batch I) ----

    @Test
    fun solanaPayNativePrecisionIsLamportExact() {
        // F-02: native SOL is 9dp and prefills a locked
        // form — 10dp must refuse at routing, 9dp routes.
        val sol = "11111111111111111111111111111111"
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=0.000000001")
                is ScanRoute.SolanaPay,
        )
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=0.0000000001")
                is ScanRoute.Unsupported,
        )
        // Trailing zeros are not precision: 1.5000000000 is
        // exactly 1.5 SOL and the form parses it exactly.
        assertTrue(
            ScanRouting.classify("solana:$sol?amount=1.5000000000")
                is ScanRoute.SolanaPay,
        )
        // SPL amount: mint decimals unknown at routing and
        // the amount is dropped downstream (never locked),
        // so the bound stays the expansion-safe 18dp.
        val mint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        assertTrue(
            ScanRouting.classify(
                "solana:$sol?amount=0.0000001&spl-token=$mint",
            ) is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify(
                "solana:$sol?amount=0.0000000000000000001&spl-token=$mint",
            ) is ScanRoute.Unsupported,
        )
    }

    @Test
    fun amountKeypadFiatSecondaryUsesPlainDecimalGate() {
        // F-03: a restored scientific fiat buffer displays
        // nothing on the secondary line (submission refuses
        // it too); a plain buffer still shows.
        fun secondary(fiatText: String): String? =
            com.bawa.wallet.ui.screens.amountDisplayTexts(
                state = AmountEntryState(
                    fiatText = fiatText,
                    mode = AmountMode.TOKEN,
                    authoritative = AmountMode.FIAT,
                ),
                decimals = 18,
                usdPrice = BigDecimal("2000"),
                fxRate = BigDecimal.ONE,
                symbol = "ETH",
                fiatFormat = { "$" + it.toPlainString() },
                fiatExactFormat = { "$" + it.toPlainString() },
            ).second
        assertNull(secondary("1e3"))
        assertNull(secondary("1e1000000"))
        assertEquals("$100", secondary("100"))
    }

    @Test
    fun cleanErrorsCapsInputAndPassesAuthoredCopy() {
        // F-04: authored plain copy passes unchanged,
        // generic "RPC" included; provider names still
        // scrub wherever they appear.
        val authored =
            "That RPC didn't answer with chain ID 8453. " +
                "Check the URL and try again."
        assertEquals(authored, CleanErrors.details(authored).en())
        assertEquals(
            "That is not an RPC overrides file.",
            CleanErrors.details("That is not an RPC overrides file.").en(),
        )
        assertFalse(
            CleanErrors.details("Blockscout exploded").en()
                .contains("Blockscout"),
        )
        // Huge input: capped before the regexes — the plain
        // reason early in the body survives, output stays
        // within the sheet cap, and a marker past the input
        // cap cannot leak into the output.
        val huge = "out of gas " + "x".repeat(100_000) +
            " rpc.helius.gg"
        val out = CleanErrors.details(huge).en()
        assertTrue(out, out.contains("out of gas"))
        assertTrue(out, out.length <= 241)
        assertFalse(out, out.contains("helius"))
        // line() classifies on the capped head only and
        // still returns a clean line for a huge body.
        val line = CleanErrors.line(
            "y".repeat(100_000), CleanErrors.Context.LOAD, "history",
        ).en()
        assertEquals("Couldn't load history. Try again.", line)
    }

    @Test
    fun absurdFiatNegativeSignAndTinySpokenBoundary() {
        // F-05: sign before the symbol at absurd magnitude,
        // every formatter.
        val hugeNegative = BigDecimal("-1.234E+100000")
        for (out in listOf(
            FiatMoney.formatPrice(hugeNegative, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatAmount(hugeNegative, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatGrouped(hugeNegative, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatCompact(hugeNegative, FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatCompactSpec(hugeNegative, FiatCurrency.USD, BigDecimal.ONE),
        )) {
            assertTrue(out, out.startsWith("-$"))
            assertFalse(out, out.contains("$-"))
        }
        // Subscript boundary: 2 zeros plain, 3 collapse.
        assertEquals(
            "$0.002458",
            TinyPricePolicy.format(
                BigDecimal("0.002458"), "$", BigDecimal.ONE,
            ),
        )
        assertEquals(
            "$0.0₃2458",
            TinyPricePolicy.format(
                BigDecimal("0.0002458"), "$", BigDecimal.ONE,
            ),
        )
        // Spoken boundary: 40 zeros plain (every zero),
        // 41 zeros exact scientific, never subscript.
        val spoken40 = TinyPricePolicy.spoken(
            BigDecimal("1E-41"), "$", BigDecimal.ONE,
        )
        assertEquals("$0." + "0".repeat(40) + "1", spoken40)
        assertEquals(
            "$1E-42",
            TinyPricePolicy.spoken(
                BigDecimal("1E-42"), "$", BigDecimal.ONE,
            ),
        )
    }

    @Test
    fun sendReviewMoneyIsInterFiguresNotMono() {
        // F-06 (VA-06): no mono money left in Send.kt — the
        // review amount, USD line and fee estimate are
        // Inter tabular figures. (Addresses render mono via
        // AddressBlock, a different file.)
        val send = mainFile("ui/screens/Send.kt")
        assertFalse(send.contains("MonoFamily"))
        assertFalse(send.contains("asMono"))
        assertTrue(send.contains("bodyLarge.asFigures()"))
    }

    // ---- SA-07 / SA-33 source pins ----

    @Test
    fun splChartHasTalkBackSemanticsAndScrub() {
        val src = mainFile("ui/screens/NonEvm.kt")
        // Mega token-chart: SPL/native delegate to the EVM
        // token page's ScrubbableChart (same anatomy); the
        // plot/readout tags + TalkBack actions live there.
        assertTrue(src.contains("TokenChartAnatomy("))
        assertTrue(src.contains("ScrubbableChart("))
        val portfolio = mainFile("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("\"chart-plot\""))
        assertTrue(portfolio.contains("policy.chartDescription("))
        assertTrue(portfolio.contains("policy.positionLabel("))
        assertTrue(portfolio.contains("CustomAccessibilityAction(previousPointLabel)"))
        assertTrue(portfolio.contains("CustomAccessibilityAction(nextPointLabel)"))
        assertTrue(portfolio.contains("CustomAccessibilityAction(firstPointLabel)"))
        assertTrue(portfolio.contains("CustomAccessibilityAction(latestPointLabel)"))
        assertTrue(mainFile("ui/DesignF4.kt").contains("detectHorizontalDragGestures")) // scrub plot component
        assertTrue(portfolio.contains("\"chart-readout\""))
        // Amount fields route through the plain-decimal parser.
        assertFalse(src.contains("BigDecimal(amount.trim())"))
    }

    @Test
    fun swapTickerScopedToFreshnessLeaf() {
        val src = mainFile("ui/screens/Swap.kt")
        assertTrue(src.contains("nowMillisState"))
        assertTrue(src.contains("derivedStateOf"))
        assertTrue(src.contains("SwapFreshnessPillLive(freshnessTextState)"))
        // The screen body never reads the per-second state.
        assertFalse(src.contains("val freshLeftSeconds"))
        assertFalse(src.contains("nowMillis - quoteAtMillis"))
    }
}
