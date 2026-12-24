package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * RECHECK F2: TON Jetton balance reads (read-only) over
 * tonapi's keyless `/accounts/<a>/jettons` (probed live
 * from the VM 10 Dec 2026: the Tether treasury account
 * returned its USD₮ balance with symbol/decimals/
 * verification). Sending lives in TonJettonSend.kt; this
 * file is the read half, including the sender's own
 * Jetton wallet address a transfer must target. A failure throws (the caller
 * renders a named error); an empty balances array is the
 * provider's attestation that the address holds none.
 * Zero balances are dropped (a drained Jetton wallet is
 * not a holding), and unverified Jettons are carried
 * with their verification state, never dressed as
 * verified — the symbol is whatever the Jetton claims.
 */
data class JettonBalance(
    val symbol: String,
    val name: String,
    val decimals: Int,
    val balanceRaw: BigInteger,
    /** tonapi verification == "whitelist". */
    val verified: Boolean,
    /** Jetton master address (raw form as reported). */
    val masterAddress: String,
    /**
     * The OWNER's Jetton wallet address for this master
     * (tonapi `wallet_address.address`) — the internal
     * message destination of a Jetton transfer. Empty
     * when the provider did not report it; the send
     * policy refuses then, never guesses it.
     */
    val walletAddress: String = "",
)

object TonJettons {

    suspend fun balances(address: String): List<JettonBalance> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${TonEndpoints.TONAPI}/accounts/$address/jettons"),
        ).jsonObject
        return parse(root)
    }

    /**
     * One Jetton balance by master, for the send review's
     * fresh re-read. Null when the provider reports no
     * holding; throws on a failed read (unknown, not zero).
     */
    suspend fun balance(address: String, masterAddress: String): JettonBalance? {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText(
                "${TonEndpoints.TONAPI}/accounts/$address/jettons/$masterAddress",
            ),
        ).jsonObject
        return parseEntry(root)
    }

    fun parse(root: JsonObject): List<JettonBalance> {
        val balances = root["balances"]?.jsonArray
            ?: throw IllegalStateException("tonapi jettons response carried no balances")
        return balances.mapNotNull { el ->
            runCatching { el.jsonObject }.getOrNull()?.let { parseEntry(it) }
        }.sortedByDescending { it.balanceRaw }
    }

    /** One balances-array entry (also the single-balance body shape). */
    fun parseEntry(entry: JsonObject): JettonBalance? {
        val balance = entry["balance"]?.jsonPrimitive?.content
            ?.toBigIntegerOrNull() ?: return null
        if (balance.signum() <= 0) return null
        val jetton = entry["jetton"]?.jsonObject ?: return null
        val symbol = jetton["symbol"]?.jsonPrimitive?.content ?: return null
        return JettonBalance(
            symbol = symbol,
            name = jetton["name"]?.jsonPrimitive?.content ?: symbol,
            decimals = jetton["decimals"]?.jsonPrimitive?.content
                ?.toIntOrNull() ?: 9,
            balanceRaw = balance,
            verified = jetton["verification"]?.jsonPrimitive?.content == "whitelist",
            masterAddress = jetton["address"]?.jsonPrimitive?.content ?: "",
            walletAddress = entry["wallet_address"]?.jsonObject
                ?.get("address")?.jsonPrimitive?.content ?: "",
        )
    }
}
