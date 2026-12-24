package com.bawa.wallet.send

import com.bawa.wallet.data.DigestPins
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.swap.SwapService
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.Bip39Wordlist
import com.bawa.wallet.ui.MnemonicDiagnoser
import com.bawa.wallet.ui.MnemonicDiagnosis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** B17 pure-logic gates: impact ceiling, failure taxonomy, fee-share,
 *  import diagnosis, digest pins, L1 fee encoding, probe decoding. */
class SafetyGatesB17Test {

    // ---- Forbidden impact ceiling -------------------------------------

    @Test
    fun impactForbiddenAtFifty() {
        assertEquals(ImpactLevel.FORBIDDEN, SwapService.impactLevel(BigDecimal("50")))
        assertEquals(ImpactLevel.FORBIDDEN, SwapService.impactLevel(BigDecimal("87.5")))
        assertEquals(ImpactLevel.FORBIDDEN, SwapService.impactLevel(BigDecimal("100")))
    }

    @Test
    fun impactBandsBelowForbiddenUnchanged() {
        assertEquals(ImpactLevel.SEVERE, SwapService.impactLevel(BigDecimal("49.9")))
        assertEquals(ImpactLevel.SEVERE, SwapService.impactLevel(BigDecimal("10")))
        assertEquals(ImpactLevel.WARN, SwapService.impactLevel(BigDecimal("5")))
        assertEquals(ImpactLevel.NONE, SwapService.impactLevel(BigDecimal("4.9")))
        assertEquals(ImpactLevel.NONE, SwapService.impactLevel(null))
    }

    // ---- Failure taxonomy (Uniswap/Blockaid table) ---------------------

    @Test
    fun taxonomyHttpErrorsArePermanent() {
        for (code in listOf(400, 404, 413, 429, 500, 503)) {
            assertEquals("HTTP $code", FailureKind.PERMANENT, FailureTaxonomy.classifyHttp(code))
        }
        assertEquals(FailureKind.PERMANENT, FailureTaxonomy.classifyUnusableResult())
    }

    @Test
    fun taxonomyConnectionErrorsAreTransient() {
        assertEquals(FailureKind.TRANSIENT, FailureTaxonomy.classifyError(UnknownHostException("dns")))
        assertEquals(FailureKind.TRANSIENT, FailureTaxonomy.classifyError(ConnectException("refused")))
    }

    @Test
    fun taxonomyTimeoutAndUnknownArePermanent() {
        assertEquals(FailureKind.PERMANENT, FailureTaxonomy.classifyError(SocketTimeoutException("slow")))
        assertEquals(FailureKind.PERMANENT, FailureTaxonomy.classifyError(IOException("weird")))
        assertEquals(FailureKind.PERMANENT, FailureTaxonomy.classifyError(RuntimeException("boom")))
    }

    // ---- Fee-share rule (Edge: > $0.01 AND >= 5%) -----------------------

    @Test
    fun feeShareBoundaries() {
        assertTrue(FeeShare.warns(BigDecimal("0.05"), BigDecimal("1.00"))) // exactly 5%
        assertTrue(FeeShare.warns(BigDecimal("0.50"), BigDecimal("4.00"))) // 12.5%
        assertFalse(FeeShare.warns(BigDecimal("0.049"), BigDecimal("1.00"))) // 4.9%
        assertFalse(FeeShare.warns(BigDecimal("0.01"), BigDecimal("0.10"))) // fee not > $0.01
        assertFalse(FeeShare.warns(BigDecimal("0.005"), BigDecimal("0.01"))) // 50% but fee tiny
        assertFalse(FeeShare.warns(null, BigDecimal("1.00")))
        assertFalse(FeeShare.warns(BigDecimal("1.00"), null))
        assertFalse(FeeShare.warns(BigDecimal("1.00"), BigDecimal.ZERO))
        assertEquals("5.0%", FeeShare.percentText(BigDecimal("0.05"), BigDecimal("1.00")))
    }

    // ---- Per-word import diagnosis --------------------------------------

    private val valid12 = "legal winner thank year wave sausage worth useful legal winner thank yellow"

    @Test
    fun diagnosisValid() {
        assertEquals(MnemonicDiagnosis.Valid, MnemonicDiagnoser.diagnose(valid12) { true })
    }

    @Test
    fun diagnosisWrongLength() {
        val d = MnemonicDiagnoser.diagnose("legal winner thank") { true }
        assertEquals(MnemonicDiagnosis.WrongLength(3), d)
        assertTrue(MnemonicDiagnoser.message(d).contains("12, 15, 18, 21 or 24"))
    }

    @Test
    fun diagnosisUnknownWordsNamed() {
        val phrase = "legal winner thank year wave sausage worth useful legal winner thank applle"
        val d = MnemonicDiagnoser.diagnose(phrase) { true }
        assertTrue(d is MnemonicDiagnosis.UnknownWords)
        d as MnemonicDiagnosis.UnknownWords
        assertEquals(listOf(12), d.positions)
        assertEquals(listOf("applle"), d.words)
        assertTrue(MnemonicDiagnoser.message(d).contains("word 12"))
    }

    @Test
    fun diagnosisBadChecksum() {
        assertEquals(MnemonicDiagnosis.BadChecksum, MnemonicDiagnoser.diagnose(valid12) { false })
    }

    // ---- Digest pins ------------------------------------------------------

    @Test
    fun wordlistPinMatchesBundledList() {
        // Also cross-checks Noone's published constant for the standard list.
        assertEquals(DigestPins.WORDLIST_SHA256, DigestPins.wordlistDigest(Bip39Wordlist.WORDS))
        DigestPins.verifyWordlist(Bip39Wordlist.WORDS) // must not throw
    }

    @Test
    fun registryPinMatchesBundledRegistry() {
        assertEquals(DigestPins.REGISTRY_SHA256, DigestPins.registryDigest(TokenRegistry.BUNDLED))
        DigestPins.verifyRegistry(TokenRegistry.BUNDLED) // must not throw
    }

    @Test
    fun tamperedDataFailsClosed() {
        val tamperedWords = Bip39Wordlist.WORDS.toMutableList().also { it[0] = "zoo" }
        assertThrows(IllegalStateException::class.java) { DigestPins.verifyWordlist(tamperedWords) }
        val tamperedRegistry = TokenRegistry.BUNDLED.toMutableList().also {
            it[0] = it[0].copy(contract = "0x0000000000000000000000000000000000000001")
        }
        assertThrows(IllegalStateException::class.java) { DigestPins.verifyRegistry(tamperedRegistry) }
    }

    // ---- L1 fee encoding ---------------------------------------------------

    @Test
    fun l1SelectorIsTheRealGetL1FeeSelector() {
        // keccak256("getL1Fee(bytes)")[0..4] — a wrong selector makes the
        // GasPriceOracle call revert (proven against the Base fork).
        val digest = org.bouncycastle.jcajce.provider.digest.Keccak.Digest256()
            .digest("getL1Fee(bytes)".toByteArray(Charsets.UTF_8))
        val selector = digest.copyOfRange(0, 4).joinToString("") { "%02x".format(it) }
        assertEquals(L1Fee.GET_L1_FEE_SELECTOR, selector)
    }

    @Test
    fun l1CallDataShape() {
        val data = L1Fee.callData(ByteArray(100) { 7 })
        assertTrue(data.startsWith("0x" + L1Fee.GET_L1_FEE_SELECTOR))
        // selector(4) + offset(32) + length(32) + padded data(128) = 196 bytes = 392 hex + 2
        assertEquals(2 + 196 * 2, data.length)
        assertTrue(L1Fee.appliesTo(com.bawa.wallet.chains.Chain.BASE))
        assertTrue(L1Fee.appliesTo(com.bawa.wallet.chains.Chain.OPTIMISM))
        assertFalse(L1Fee.appliesTo(com.bawa.wallet.chains.Chain.ETHEREUM))
        assertFalse(L1Fee.appliesTo(com.bawa.wallet.chains.Chain.ARBITRUM))
    }

    // ---- Recipient probe string decoding ------------------------------------

    @Test
    fun probeDecodesAbiString() {
        // ABI encoding of the string "USD Coin": offset 32, length 8, data.
        val hex = "0x" +
            "0000000000000000000000000000000000000000000000000000000000000020" +
            "0000000000000000000000000000000000000000000000000000000000000008" +
            "55534420436f696e000000000000000000000000000000000000000000000000"
        assertEquals("USD Coin", RecipientProbe.decodeAbiString(hex))
    }

    @Test
    fun probeDecodesBytes32Symbol() {
        // "MKR" as a legacy bytes32 value.
        val hex = "0x" + "4d4b52" + "00".repeat(29)
        assertEquals("MKR", RecipientProbe.decodeAbiString(hex))
        assertEquals(null, RecipientProbe.decodeAbiString("0x"))
        assertEquals(null, RecipientProbe.decodeAbiString(null))
    }

    // ---- Recipient probe classification (B25 regression) ---------------------

    private fun uintWord(value: Long): String =
        "0x" + value.toString(16).padStart(64, '0')

    @Test
    fun probeClassifyEoaEmptyAnswersAreNotToken() {
        // Every EOA answers eth_call with "0x" (no code). That is
        // empty data, not the number 0 — never a token contract.
        val result = RecipientProbe.classify("0x", "0x", "0x", "0x")
        assertEquals(RecipientProbeResult.NotTokenContract, result)
    }

    @Test
    fun probeClassifyNullAndShortAnswersAreNotToken() {
        assertEquals(
            RecipientProbeResult.NotTokenContract,
            RecipientProbe.classify(null, uintWord(0), null, null),
        )
        assertEquals(
            RecipientProbeResult.NotTokenContract,
            RecipientProbe.classify(uintWord(18), "0x1234", null, null),
        )
    }

    @Test
    fun probeClassifyRealTokenShape() {
        val nameHex = "0x" +
            "0000000000000000000000000000000000000000000000000000000000000020" +
            "0000000000000000000000000000000000000000000000000000000000000008" +
            "55534420436f696e000000000000000000000000000000000000000000000000"
        val result = RecipientProbe.classify(uintWord(6), uintWord(1_000_000), nameHex, null)
        assertTrue(result is RecipientProbeResult.TokenContract)
        assertEquals("USD Coin", (result as RecipientProbeResult.TokenContract).name)
    }
}
