package com.bawa.wallet.history

import com.bawa.wallet.chains.Hex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigInteger

/**
 * BUGFIX B4b (CORE-405): transaction-detail fields read from
 * the chain itself (eth_getTransactionByHash + receipt) —
 * keyless, every EVM chain, including the ones without
 * Blockscout. Every field is nullable: absent stays absent on
 * the detail screen, never a fabricated zero.
 */
object TxDetailPolicy {

    data class Detail(
        val blockNumber: Long?,
        val nonce: Long?,
        val gasUsed: BigInteger?,
        val effectiveGasPriceWei: BigInteger?,
        val feeWei: BigInteger?,
        val statusOk: Boolean?,
        val from: String?,
        val to: String?,
        val valueWei: BigInteger?,
        val inputSelector: String?,
    )

    private fun str(obj: JsonObject?, key: String): String? =
        (obj?.get(key) as? JsonPrimitive)?.content

    private fun quantity(obj: JsonObject?, key: String): BigInteger? =
        str(obj, key)?.let { runCatching { Hex.parseQuantity(it) }.getOrNull() }

    fun parse(tx: JsonObject?, receipt: JsonObject?): Detail {
        val gasUsed = quantity(receipt, "gasUsed")
        val gasPrice = quantity(receipt, "effectiveGasPrice")
            ?: quantity(tx, "gasPrice")
        val fee = if (gasUsed != null && gasPrice != null) {
            gasUsed * gasPrice
        } else {
            null
        }
        val input = str(tx, "input")?.removePrefix("0x")
        return Detail(
            blockNumber = quantity(receipt, "blockNumber")?.toLong()
                ?: quantity(tx, "blockNumber")?.toLong(),
            nonce = quantity(tx, "nonce")?.toLong(),
            gasUsed = gasUsed,
            effectiveGasPriceWei = gasPrice,
            feeWei = fee,
            statusOk = str(receipt, "status")?.let {
                runCatching { Hex.parseQuantity(it) == BigInteger.ONE }
                    .getOrNull()
            },
            from = str(tx, "from"),
            to = str(tx, "to"),
            valueWei = quantity(tx, "value"),
            inputSelector = input?.takeIf { it.length >= 8 }?.take(8),
        )
    }

    /** Gwei text for the gas-price row; null in, null out. */
    fun gweiText(wei: BigInteger?): String? = wei?.let {
        java.math.BigDecimal(it).movePointLeft(9)
            .stripTrailingZeros().toPlainString() + " gwei"
    }
}
