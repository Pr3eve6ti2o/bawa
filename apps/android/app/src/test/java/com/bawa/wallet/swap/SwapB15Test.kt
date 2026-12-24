package com.bawa.wallet.swap

import com.bawa.wallet.send.SendBlockedException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * B15: pre-sign swap verification, price-impact bands, and USD
 * estimate parsing. Fixtures mirror SwapSafetyTest's quote shape.
 */
class SwapB15Test {
    private val service = SwapService()
    private val emptyRaw = Json.parseToJsonElement("{}").jsonObject
    private val owner = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
    private val ownerHex = "f39fd6e51aad88f6f4ce6ab8827279cfffb92266"

    // F5 (DL-219): shared fixture builder (SwapQuoteFixtures).
    private fun quote(txData: String) = SwapQuoteFixtures.quote(txData = txData)

    @Test
    fun calldataPayingOwnerPasses() {
        // selector + a word embedding the owner address (receiver slot).
        val data = "0x12345678" + "000000000000000000000000" + ownerHex + "00".repeat(32)
        val q = quote(data)
        service.verifyCalldata(q, owner)
        // DL-215: explicit postcondition + paired mutation —
        // the same calldata paying someone else must block, so
        // a hollowed-out verifyCalldata cannot pass this leg.
        assertEquals(data, q.txData)
        assertThrows(SendBlockedException::class.java) {
            service.verifyCalldata(
                quote(data.replace(ownerHex, "70997970c51812dc3a010c7d01b50e0d17dc79c8")),
                owner,
            )
        }
    }

    @Test
    fun calldataPayingSomeoneElseBlocked() {
        val data = "0x12345678" + "000000000000000000000000" +
            "70997970c51812dc3a010c7d01b50e0d17dc79c8" + "00".repeat(32)
        assertThrows(SendBlockedException::class.java) { service.verifyCalldata(quote(data), owner) }
    }

    @Test
    fun calldataWithEmbeddedApproveBlocked() {
        val data = "0x12345678" + "000000000000000000000000" + ownerHex +
            SwapService.APPROVE_SELECTOR + "00".repeat(28)
        assertThrows(SendBlockedException::class.java) { service.verifyCalldata(quote(data), owner) }
    }

    @Test
    fun topLevelApproveBlocked() {
        val data = "0x" + SwapService.APPROVE_SELECTOR +
            "000000000000000000000000" + ownerHex + "00".repeat(32)
        assertThrows(SendBlockedException::class.java) { service.verifyCalldata(quote(data), owner) }
    }

    @Test
    fun tooShortCalldataBlocked() {
        assertThrows(SendBlockedException::class.java) { service.verifyCalldata(quote("0x1234"), owner) }
    }

    @Test
    fun priceImpactBands() {
        assertEquals(
            ImpactLevel.NONE,
            SwapService.impactLevel(SwapService.priceImpactPercent(BigDecimal("100"), BigDecimal("98"))),
        )
        assertEquals(
            ImpactLevel.WARN,
            SwapService.impactLevel(SwapService.priceImpactPercent(BigDecimal("100"), BigDecimal("93"))),
        )
        assertEquals(
            ImpactLevel.SEVERE,
            SwapService.impactLevel(SwapService.priceImpactPercent(BigDecimal("100"), BigDecimal("85"))),
        )
        assertNull(SwapService.priceImpactPercent(null, BigDecimal("1")))
        assertNull(SwapService.priceImpactPercent(BigDecimal.ZERO, BigDecimal("1")))
    }

    @Test
    fun parseQuoteReadsUsdEstimates() {
        val json = """
        {
          "id": "q1", "type": "lifi", "tool": "test",
          "action": {
            "fromChainId": 8453, "toChainId": 8453, "fromAmount": "10000000000000000",
            "fromToken": {"address": "0x0000000000000000000000000000000000000000"},
            "toToken": {"address": "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"}
          },
          "estimate": {
            "toAmount": "9900000", "toAmountMin": "9800000",
            "approvalAddress": "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            "fromAmountUSD": "30.84", "toAmountUSD": "29.10",
            "gasCosts": [{"amountUSD": "0.42"}, {"amountUSD": "0.08"}]
          },
          "transactionRequest": {
            "to": "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            "data": "0x12345678", "value": "0x2386f26fc10000", "gasLimit": "0x493e0"
          }
        }
        """.trimIndent()
        val q = LifiClient.parseQuote(Json.parseToJsonElement(json).jsonObject)
        assertEquals(0, BigDecimal("30.84").compareTo(q.fromAmountUsd))
        assertEquals(0, BigDecimal("29.10").compareTo(q.toAmountUsd))
        assertEquals(0, BigDecimal("0.50").compareTo(q.gasCostUsd))
    }
}
