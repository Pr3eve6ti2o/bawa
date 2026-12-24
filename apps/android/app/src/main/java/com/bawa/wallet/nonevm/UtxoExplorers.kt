package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R7 (UPSTREAM-DATA Batch 3): the keyless public explorers for the
 * five UTXO chains. Every endpoint below was probed live from
 * the VM on 9 Dec 2026 (full log in
 * branches/IMPORTEDB3-utxo-chains.md); no Upstream endpoint is used
 * anywhere, and no API key exists or is ever embedded.
 *
 * Provider map:
 * - LTC: litecoinspace.org — mempool.space-team esplora, the
 *   same API shape as [BtcService] with a different base URL
 *   (balance, UTXOs, /v1/fees/recommended, POST /tx, tip).
 * - DOGE / DASH: BlockCypher public API (no key; the free tier
 *   is rate-limited, so the app reads the balance on refresh
 *   and UTXOs/fees only at prepare time).
 * - BCH: Blockchair public API (one dashboards call covers
 *   balance + UTXOs; broadcast via /push/transaction).
 * - ZEC: SoChain v3 (balance only — v3 dropped the unspent
 *   and broadcast endpoints, so ZEC has no send path).
 *
 * The shared UTXO model is [BtcUtxo]: confirmation status is
 * carried (BtcSpendPolicy), and for the BlockCypher/Blockchair
 * legs an output counts as confirmed only when the explorer
 * reports confirmations > 0. The BTC track's own-change
 * allowance (spending our own unconfirmed change) is NOT
 * extended to these chains: their UTXO reads carry no funding
 * transaction, so an unconfirmed output is simply never
 * spendable here (isOwnChange stays false) — stricter than
 * BTC, never looser.
 */
object UtxoExplorerEndpoints {
    const val LITECOINSPACE = "https://litecoinspace.org/api"
    const val BLOCKCHAIR = "https://api.blockchair.com"
    const val BLOCKCYPHER = "https://api.blockcypher.com"
    const val SOCHAIN = "https://sochain.com"

    /** Every base URL the R7 explorers use — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(LITECOINSPACE, BLOCKCHAIR, BLOCKCYPHER, SOCHAIN)
}
object Blockchair {

    /**
     * Pure parse of one Blockchair dashboards/address response
     * (data.{address}): balance in satoshis + the UTXO list.
     * A response with no address block is an UNKNOWN balance,
     * not zero (the AUD-057 discipline) — the caller throws.
     * UTXO txids use the tx_hash_big_endian form (the display
     * form the signer reverses); the plain tx_hash field is
     * the little-endian form and must never be used as a txid.
     */
    fun parseDashboard(root: JsonObject, address: String): Pair<BigInteger, List<BtcUtxo>> {
        val data = root["data"]?.jsonObject
            ?: throw IllegalStateException("Blockchair response carried no data")
        val entry = data[address]?.jsonObject
            ?: throw IllegalStateException("Blockchair response carried no entry for $address")
        val addr = entry["address"]?.jsonObject
            ?: throw IllegalStateException("Blockchair response carried no address block")
        val balance = addr["balance"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Blockchair response carried no balance")
        val utxos = entry["utxo"]?.jsonArray?.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val txid = o["tx_hash_big_endian"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val vout = o["tx_output_n"]?.jsonPrimitive?.content?.toIntOrNull()
                ?: return@mapNotNull null
            val value = o["value"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: return@mapNotNull null
            val confirmations = o["confirmations"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            BtcUtxo(txid = txid, vout = vout, valueSats = value, confirmed = confirmations > 0)
        } ?: emptyList()
        return BigInteger.valueOf(balance) to utxos
    }

    /** Pure parse of the push response: the broadcast tx hash. */
    fun parseBroadcast(root: JsonObject): String =
        root["data"]?.jsonObject?.get("transaction_hash")?.jsonPrimitive?.content
            ?: throw IllegalStateException("Blockchair push returned no transaction_hash: $root")
}

class BlockchairService(
    private val baseUrl: String = UtxoExplorerEndpoints.BLOCKCHAIR,
) {
    /** [chainSlug] is Blockchair's path segment ("bitcoin-cash"). */
    suspend fun dashboard(chainSlug: String, address: String): Pair<BigInteger, List<BtcUtxo>> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("$baseUrl/$chainSlug/dashboards/address/$address?limit=1"),
        ).jsonObject
        return Blockchair.parseDashboard(root, address)
    }

    suspend fun balanceSats(chainSlug: String, address: String): BigInteger =
        dashboard(chainSlug, address).first

    suspend fun utxos(chainSlug: String, address: String): List<BtcUtxo> =
        dashboard(chainSlug, address).second

    /**
     * RECHECK F2: confirmation count for one transaction —
     * tip height (stats) minus the transaction's block
     * height plus one. Null when either read cannot derive
     * it (the PR-6 rule: no line, never a guessed figure).
     */
    suspend fun confirmations(chainSlug: String, txid: String): Long? =
        runCatching {
            val detail = NonEvmHttp.parse(
                NonEvmHttp.getText("$baseUrl/$chainSlug/dashboards/transaction/$txid"),
            ).jsonObject
            val blockId = detail["data"]?.jsonObject?.get(txid)?.jsonObject
                ?.get("transaction")?.jsonObject
                ?.get("block_id")?.jsonPrimitive?.content?.toLongOrNull()
                ?: return@runCatching null
            if (blockId <= 0) return@runCatching 0L
            val stats = NonEvmHttp.parse(
                NonEvmHttp.getText("$baseUrl/$chainSlug/stats"),
            ).jsonObject
            val tip = stats["data"]?.jsonObject
                ?.get("best_block_height")?.jsonPrimitive?.content?.toLongOrNull()
                ?: return@runCatching null
            (tip - blockId + 1).coerceAtLeast(0L)
        }.getOrNull()

    /** Broadcasts a signed raw transaction (hex); returns the txid. */
    suspend fun broadcast(chainSlug: String, rawTxHex: String): String {
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson(
                "$baseUrl/$chainSlug/push/transaction",
                "{\"data\":\"$rawTxHex\"}",
            ),
        ).jsonObject
        return Blockchair.parseBroadcast(root)
    }
}

object BlockCypher {

    /**
     * Pure parse of one BlockCypher address response: the
     * confirmed final balance in satoshis. A missing
     * final_balance is UNKNOWN, not zero (AUD-057).
     */
    fun parseBalance(root: JsonObject): BigInteger {
        val balance = root["final_balance"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("BlockCypher response carried no final_balance")
        return BigInteger.valueOf(balance)
    }

    /**
     * Pure parse of the unspentOnly txrefs list: each ref is
     * one unspent output (tx_hash, tx_output_n, value in
     * satoshis, confirmations). A ref whose confirmations are
     * 0 is unconfirmed — carried as such, never assumed
     * confirmed. Refs flagged spent are skipped (the endpoint
     * is asked for unspentOnly, but the filter is enforced
     * here too, so a server-side surprise cannot smuggle a
     * spent output into the planner).
     */
    fun parseUtxos(root: JsonObject): List<BtcUtxo> {
        val refs = root["txrefs"]?.jsonArray ?: return emptyList()
        return refs.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val spent = o["spent"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
            if (spent) return@mapNotNull null
            val txid = o["tx_hash"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val vout = o["tx_output_n"]?.jsonPrimitive?.content?.toIntOrNull()
                ?: return@mapNotNull null
            val value = o["value"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: return@mapNotNull null
            val confirmations = o["confirmations"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            BtcUtxo(txid = txid, vout = vout, valueSats = value, confirmed = confirmations > 0)
        }
    }

    /**
     * Pure parse of the chain resource's fee fields: the medium
     * fee per kilobyte, converted to sat/vB (ceiling division,
     * floored at 1). The medium tier is the planner's rate —
     * the low tier risks a stuck transaction on a busy chain,
     * the high tier overpays.
     */
    fun parseFeeRateSatPerVb(root: JsonObject): Long {
        val perKb = root["medium_fee_per_kb"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("BlockCypher response carried no medium_fee_per_kb")
        return maxOf(1L, (perKb + 999L) / 1000L)
    }

    /** Pure parse of the push response: the broadcast tx hash. */
    fun parseBroadcast(root: JsonObject): String =
        root["tx"]?.jsonObject?.get("hash")?.jsonPrimitive?.content
            ?: throw IllegalStateException("BlockCypher push returned no tx hash: $root")

    /** Pure parse of a transaction read: its confirmation count. */
    fun parseConfirmations(root: JsonObject): Long? =
        root["confirmations"]?.jsonPrimitive?.content?.toLongOrNull()
}

/** BlockCypher public API for one coin ([coinSlug] "doge" / "dash"). */
class BlockCypherService(private val coinSlug: String) {
    private val baseUrl = "${UtxoExplorerEndpoints.BLOCKCYPHER}/v1/$coinSlug/main"

    suspend fun balanceSats(address: String): BigInteger {
        val root = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/addrs/$address")).jsonObject
        return BlockCypher.parseBalance(root)
    }

    /** Unspent outputs for [address] (at most 200 — the
     *  planner's input cap is the same shape as the BTC
     *  track's unbounded esplora list, bounded here because
     *  the endpoint pages). */
    suspend fun utxos(address: String): List<BtcUtxo> {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("$baseUrl/addrs/$address?unspentOnly=true&limit=200"),
        ).jsonObject
        return BlockCypher.parseUtxos(root)
    }

    suspend fun feeRateSatPerVb(): Long {
        val root = NonEvmHttp.parse(NonEvmHttp.getText(baseUrl)).jsonObject
        return BlockCypher.parseFeeRateSatPerVb(root)
    }

    /** Broadcasts a signed raw transaction (hex); returns the tx hash. */
    suspend fun broadcast(rawTxHex: String): String {
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson("$baseUrl/txs/push", "{\"tx\":\"$rawTxHex\"}"),
        ).jsonObject
        return BlockCypher.parseBroadcast(root)
    }

    /** Confirmation count for a transaction, null when unreadable. */
    suspend fun confirmations(txid: String): Long? = runCatching {
        val root = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/txs/$txid")).jsonObject
        BlockCypher.parseConfirmations(root)
    }.getOrNull()
}

object SoChain {

    /**
     * Pure parse of a SoChain v3 balance response: confirmed +
     * unconfirmed are decimal coin strings; the balance is the
     * CONFIRMED leg only, converted to satoshis — matching the
     * BTC track, which also reads confirmed (chain_stats) and
     * never counts mempool funds as held. A non-success status
     * is UNKNOWN, not zero.
     */
    fun parseBalance(root: JsonObject): BigInteger {
        if (root["status"]?.jsonPrimitive?.content != "success") {
            throw IllegalStateException("SoChain balance read failed: $root")
        }
        val data = root["data"]?.jsonObject
            ?: throw IllegalStateException("SoChain response carried no data")
        val confirmed = data["confirmed"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("SoChain response carried no confirmed balance")
        val decimal = confirmed.toBigDecimalOrNull()
            ?: throw IllegalStateException("SoChain confirmed balance is not a decimal: $confirmed")
        return decimal.movePointRight(8).toBigIntegerExact()
    }
}

/** SoChain v3 public API (no key) — ZEC balance only; v3
 *  dropped the unspent and broadcast endpoints, which is why
 *  ZEC has no send path (see UtxoChains). */
class SoChainService {
    suspend fun balanceSats(network: String, address: String): BigInteger {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${UtxoExplorerEndpoints.SOCHAIN}/api/v3/balance/$network/$address"),
        ).jsonObject
        return SoChain.parseBalance(root)
    }
}
