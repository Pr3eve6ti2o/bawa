package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.SendBlockedException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * JOB5-2F — swap Mediums F1, F2, F3 (MODULE-swap.md).
 *
 * F1: the execution entry points (swapIntent /
 * approvalIntentIfNeeded) enforce validateQuote themselves,
 * as the AUD-069 comment always claimed — an invalid quote
 * reaching them directly is refused before any RPC or signable
 * data is used. The execution fixtures carry calldata paying
 * the owner, so pre-fix the entry points pass their own
 * checks and proceed toward the send pipeline: the refusals
 * asserted here (by type AND message) cannot occur pre-fix.
 *
 * F2: a known price impact becoming UNKNOWN on a re-quote
 * counts as worse, so the diff prompt fires.
 *
 * F3: validateQuote enforces the receive-side invariants
 * (toAmount > 0, toAmountMin > 0, toAmountMin <= toAmount)
 * and the LI.FI parser rejects negative integers.
 */
class SwapWave2FTest {
    private val service = SwapService()
    private val emptyRaw = Json.parseToJsonElement("{}").jsonObject

    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val nativeZero = "0x0000000000000000000000000000000000000000"
    private val amount = BigInteger("10000000000000000")
    private val owner = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
    private val ownerHex = "f39fd6e51aad88f6f4ce6ab8827279cfffb92266"

    /** Calldata that passes verifyCalldata: selector + a word embedding the owner. */
    private val ownerCalldata = "0x12345678" + "000000000000000000000000" + ownerHex + "00".repeat(32)

    private fun quote(
        txTo: String = SwapService.LIFI_DIAMOND,
        fromChainId: Long = 8453,
        fromToken: String = nativeZero,
        toAmount: BigInteger = BigInteger("9900000"),
        toAmountMin: BigInteger = BigInteger("9800000"),
        txValue: BigInteger = amount,
        fromAmountUsd: BigDecimal? = null,
        toAmountUsd: BigDecimal? = null,
    ) = SwapQuote(
        id = "test", tool = "test",
        fromChainId = fromChainId, toChainId = 8453,
        fromToken = fromToken, toToken = baseUsdc,
        fromAmount = amount, toAmount = toAmount, toAmountMin = toAmountMin,
        approvalAddress = SwapService.LIFI_DIAMOND,
        txTo = txTo, txData = ownerCalldata, txValue = txValue,
        txGasLimit = BigInteger.valueOf(300_000),
        fromAmountUsd = fromAmountUsd,
        toAmountUsd = toAmountUsd,
    )

    /** A token-from quote for the approval path (token swaps carry no native value). */
    private fun tokenQuote(
        fromChainId: Long = 8453,
        fromAmountUsd: BigDecimal? = null,
        toAmountUsd: BigDecimal? = null,
    ) = quote(
        fromChainId = fromChainId,
        fromToken = baseUsdc,
        txValue = BigInteger.ZERO,
        fromAmountUsd = fromAmountUsd,
        toAmountUsd = toAmountUsd,
    ).copy(toToken = nativeZero)

    // ---- F1: execution-entry enforcement ----

    @Test
    fun swapIntentRefusesForbiddenImpactQuoteDirectly() {
        val q = quote(fromAmountUsd = BigDecimal("100"), toAmountUsd = BigDecimal("40"))
        val e = assertThrows(SendBlockedException::class.java) {
            runBlocking { service.swapIntent(Chain.BASE, q, owner) }
        }
        assertTrue(e.message!!.contains("forbidden band"))
    }

    @Test
    fun swapIntentRefusesOutOfPolicyTargetDirectly() {
        val q = quote(txTo = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8")
        val e = assertThrows(SendBlockedException::class.java) {
            runBlocking { service.swapIntent(Chain.BASE, q, owner) }
        }
        assertTrue(e.message!!.contains("not in the contract policy"))
    }

    @Test
    fun approvalIntentRefusesForbiddenImpactQuoteDirectly() {
        val q = tokenQuote(fromAmountUsd = BigDecimal("100"), toAmountUsd = BigDecimal("40"))
        val e = assertThrows(SendBlockedException::class.java) {
            runBlocking { service.approvalIntentIfNeeded(Chain.BASE, q, owner) }
        }
        assertTrue(e.message!!.contains("forbidden band"))
    }

    @Test
    fun approvalIntentRefusesQuoteForAnotherChain() {
        // Pre-fix the approval path never asserted the quote's
        // chain and went straight to an allowance read on the
        // caller's chain.
        val q = tokenQuote(fromChainId = 1)
        val e = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.approvalIntentIfNeeded(Chain.BASE, q, owner) }
        }
        assertEquals("quote is for chain 1, not 8453", e.message)
    }

    // ---- F2: known impact becoming UNKNOWN prompts ----

    @Test
    fun knownImpactBecomingUnknownIsWorseAndDiffs() {
        val old = quote(fromAmountUsd = BigDecimal("100"), toAmountUsd = BigDecimal("99"))
        val new = quote()
        assertTrue(QuoteDiffPolicy.isWorse(old, new))
        val diffs = QuoteDiffPolicy.diffs(
            old = old,
            new = new,
            formatAmount = { "amt:$it" },
            formatFee = { "fee:$it" },
            formatImpact = { it?.let { p -> "imp:$p" } ?: "imp:unknown" },
        )
        assertEquals(listOf("Price impact"), diffs.map { it.field })
        assertEquals("imp:unknown", diffs[0].newText)
    }

    // ---- F3: receive-side invariants in validateQuote ----

    @Test
    fun zeroToAmountRefused() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(toAmount = BigInteger.ZERO, toAmountMin = BigInteger.ZERO),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }

    @Test
    fun zeroToAmountMinRefused() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(toAmountMin = BigInteger.ZERO),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }

    @Test
    fun toAmountMinAboveToAmountRefused() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(toAmount = BigInteger("9000000"), toAmountMin = BigInteger("9900000")),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }

    // ---- F3: negative integers rejected at parse ----

    private fun quoteJson(fromAmount: String = "10000000000000000", toAmount: String = "9900000", toAmountMin: String = "9800000") = """
    {
      "id": "q1", "type": "lifi", "tool": "test",
      "action": {
        "fromChainId": 8453, "toChainId": 8453, "fromAmount": "$fromAmount",
        "fromToken": {"address": "0x0000000000000000000000000000000000000000"},
        "toToken": {"address": "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"}
      },
      "estimate": {
        "toAmount": "$toAmount", "toAmountMin": "$toAmountMin",
        "approvalAddress": "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"
      },
      "transactionRequest": {
        "to": "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
        "data": "0x12345678", "value": "0x2386f26fc10000", "gasLimit": "0x493e0"
      }
    }
    """.trimIndent()

    @Test
    fun parseQuoteRejectsNegativeToAmount() {
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(Json.parseToJsonElement(quoteJson(toAmount = "-5")).jsonObject)
        }
    }

    @Test
    fun parseQuoteRejectsNegativeToAmountMin() {
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(Json.parseToJsonElement(quoteJson(toAmountMin = "-1")).jsonObject)
        }
    }

    @Test
    fun parseQuoteRejectsNegativeFromAmount() {
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(Json.parseToJsonElement(quoteJson(fromAmount = "-100")).jsonObject)
        }
    }
}
