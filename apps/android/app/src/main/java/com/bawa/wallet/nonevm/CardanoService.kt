package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * R6 (UPSTREAM-DATA Batch 4d): the Cardano client —
 * address info, UTXOs, tip, broadcast and
 * confirmations, all over the public Koios API (see
 * [CardanoEndpoints]). No Upstream endpoint is used
 * anywhere, and no API key exists or is ever embedded.
 *
 * There is NO verified fallback host: Koios is the
 * only keyless Cardano indexer the VM can reach (the
 * candidates probed on 9 Dec 2026 — Blockfrost,
 * Maestro, Dandelion — are keyed). A failed read is
 * an unknown balance under the AUD-016 discipline,
 * never a fabricated zero. A broadcast retries on a
 * TRANSPORT failure only — a parsed Koios rejection
 * (an HTTP 400 with a message) is the network's
 * definitive answer and is never retried (the Cosmos
 * precedent: a parsed rejection is proof, not a dead
 * host). Every failure mode ends in a throw, which the
 * caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline.
 *
 * The absent-address discipline (probed live 9 Dec
 * 2026, corrected by the B4d reconciliation run
 * 10 Dec 2026): for the GET endpoints used here,
 * Koios answers an address with no on-chain history
 * with HTTP 404 (address_info, address_utxos) and an
 * unknown transaction with HTTP 404 (tx_info) — the
 * indexer's attestation that the address holds
 * 0 ADA and no UTXOs. Exactly that 404 (and an empty
 * array on a 200, which the parses also accept) maps
 * to the absent value; every other failure throws.
 *
 * The TTL for a transfer is the tip slot + 3600 (one
 * hour of slots — the Cardano convention for a
 * transaction that must not linger).
 */
class CardanoService {

    /**
     * A GET that returns a JSON array, mapping Koios's
     * HTTP 404 to the empty array (the absent case —
     * see the class doc). Every other failure throws.
     */
    private suspend fun getArrayOrAbsent(url: String): JsonArray {
        val text = try {
            NonEvmHttp.getText(url)
        } catch (e: IllegalStateException) {
            if ((e.message ?: "").startsWith("HTTP 404")) return JsonArray(emptyList())
            throw e
        }
        return NonEvmHttp.parse(text).jsonArray
    }

    /** The address info (balance in lovelace + whether the address is known). */
    suspend fun addressInfo(address: String): CardanoAddressInfo {
        val url = "${CardanoEndpoints.KOIOS}/address_info?_address=${java.net.URLEncoder.encode(address, Charsets.UTF_8.name())}"
        return CardanoParses.parseAddressInfo(getArrayOrAbsent(url))
    }

    /** The spendable UTXOs of an address (the signer's inputs). */
    suspend fun addressUtxos(address: String): List<NonEvmSigner.CardanoUtxoInput> {
        val url = "${CardanoEndpoints.KOIOS}/address_utxos?_address=${java.net.URLEncoder.encode(address, Charsets.UTF_8.name())}"
        return CardanoParses.parseAddressUtxos(getArrayOrAbsent(url))
    }

    /** The chain tip (slot + block number). */
    suspend fun tip(): CardanoTip {
        val array = NonEvmHttp.parse(
            NonEvmHttp.getText("${CardanoEndpoints.KOIOS}/tip"),
        ).jsonArray
        return CardanoParses.parseTip(array)
    }

    /**
     * The epoch parameters (min-fee coefficients, key
     * deposit). Koios returns a one-element ARRAY
     * (like /tip), not an object — found by the B4d
     * instrumented run.
     */
    suspend fun epochParams(): CardanoEpochParams {
        val array = NonEvmHttp.parse(
            NonEvmHttp.getText("${CardanoEndpoints.KOIOS}/epoch_params"),
        ).jsonArray
        return CardanoParses.parseEpochParams(array)
    }

    /**
     * Broadcasts a signed transaction (CBOR hex); returns
     * the transaction id (0x + 64 hex). Throws with
     * Koios's own wording when the network rejects the
     * transaction — that rejection is the caller's proof
     * the endpoint is live, and the wording is Koios's
     * own.
     */
    suspend fun broadcast(signedTxHex: String): String {
        val bytes = SinglesHash.hexToBytes(signedTxHex)
        val text = NonEvmHttp.postBytes(
            "${CardanoEndpoints.KOIOS}/submittx",
            bytes,
            "application/cbor",
        )
        return CardanoParses.parseBroadcast(text)
    }

    /** One transaction by hash, or null when Koios has no record of it yet. */
    suspend fun txInfo(txHash: String): CardanoTxInfo? {
        val url = "${CardanoEndpoints.KOIOS}/tx_info?_tx_hash=${java.net.URLEncoder.encode(txHash, Charsets.UTF_8.name())}"
        return CardanoParses.parseTxInfo(getArrayOrAbsent(url))
    }

    /**
     * Confirmations for a broadcast transaction: the
     * tip block number minus the transaction's block
     * number plus one. Null whenever the count cannot
     * be derived — the caller renders no line, never a
     * guessed figure (the PR-6 rule).
     */
    suspend fun confirmations(txHash: String): Long? {
        val tx = txInfo(txHash) ?: return null
        val tipBlock = runCatching { tip().blockNo }.getOrNull() ?: return null
        return (tipBlock - tx.blockNo + 1).coerceAtLeast(0L)
    }
}

/** The on-chain Cardano address info. */
data class CardanoAddressInfo(val balanceLovelace: Long, val exists: Boolean)

/** The chain tip. */
data class CardanoTip(val slot: Long, val blockNo: Long)

/** The epoch fee parameters. */
data class CardanoEpochParams(val minFeeA: Long, val minFeeB: Long, val keyDeposit: Long)

/** One transaction's inclusion state on Cardano. */
data class CardanoTxInfo(val txHash: String, val blockNo: Long)

/**
 * The pure parses behind [CardanoService] —
 * JVM-testable against the live-probe response shapes
 * (see branches/IMPORTEDB4d-singles.md). Every parse throws
 * on a missing figure (the AUD-057 discipline:
 * unknown, never zero) except the not-found cases,
 * where Koios's empty array IS the attestation.
 */
object CardanoParses {

    /** The balance from an /address_info read (an empty array is the absent address). */
    fun parseAddressInfo(array: JsonArray): CardanoAddressInfo {
        if (array.isEmpty()) return CardanoAddressInfo(balanceLovelace = 0L, exists = false)
        val first = array[0].jsonObject
        val balance = first["balance"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano address_info carried no balance")
        return CardanoAddressInfo(balanceLovelace = balance, exists = true)
    }

    /** The UTXOs from an /address_utxos read (an empty array is the absent address). */
    fun parseAddressUtxos(array: JsonArray): List<NonEvmSigner.CardanoUtxoInput> {
        return array.map { element ->
            val obj = element.jsonObject
            val txHash = obj["tx_hash"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Cardano UTXO carried no tx_hash")
            val index = obj["tx_index"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("Cardano UTXO carried no tx_index")
            val value = obj["value"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("Cardano UTXO carried no value")
            val address = obj["address"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Cardano UTXO carried no address")
            NonEvmSigner.CardanoUtxoInput(
                txHashHex = txHash,
                outputIndex = index,
                amountLovelace = value,
                address = address,
            )
        }
    }

    /**
     * The tip from a /tip read (a one-element array).
     * Koios returns the absolute slot as "abs_slot"
     * (there is no "slot_no" field — found by the B4d
     * instrumented run); "slot_no" is kept as a
     * fallback only.
     */
    fun parseTip(array: JsonArray): CardanoTip {
        val first = array.firstOrNull()?.jsonObject
            ?: throw IllegalStateException("Cardano tip carried no entries")
        val slot = first["abs_slot"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: first["slot_no"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano tip carried no abs_slot")
        val blockNo = first["block_no"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano tip carried no block_no")
        return CardanoTip(slot = slot, blockNo = blockNo)
    }

    /** The epoch parameters from an /epoch_params read (a one-element array). */
    fun parseEpochParams(array: JsonArray): CardanoEpochParams {
        val root = array.firstOrNull()?.jsonObject
            ?: throw IllegalStateException("Cardano epoch_params carried no entries")
        val minFeeA = root["min_fee_a"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano epoch_params carried no min_fee_a")
        val minFeeB = root["min_fee_b"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano epoch_params carried no min_fee_b")
        val keyDeposit = root["key_deposit"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano epoch_params carried no key_deposit")
        return CardanoEpochParams(minFeeA = minFeeA, minFeeB = minFeeB, keyDeposit = keyDeposit)
    }

    /**
     * The transaction id from a /submittx response (a
     * plain-text 0x + 64-hex hash). Anything else is the
     * rejection, thrown with Koios's own wording.
     */
    fun parseBroadcast(text: String): String {
        val trimmed = text.trim()
        check(trimmed.length == 66 && trimmed.startsWith("0x")) {
            "Cardano broadcast rejected: $trimmed"
        }
        return trimmed
    }

    /** The inclusion state from a /tx_info read (an empty array is the unknown tx). */
    fun parseTxInfo(array: JsonArray): CardanoTxInfo? {
        if (array.isEmpty()) return null
        val first = array[0].jsonObject
        val txHash = first["tx_hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Cardano tx_info carried no tx_hash")
        val blockNo = first["block_no"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cardano tx_info carried no block_no")
        return CardanoTxInfo(txHash = txHash, blockNo = blockNo)
    }
}

/**
 * The keyless public Cardano endpoint, one auditable
 * place. api.koios.rest (the Koios public API) was
 * probed live from the VM on 9 Dec 2026 (tip, an
 * address_info + UTXOs for a published address,
 * epoch_params with min_fee_a 44 / min_fee_b 155381,
 * a submittx of garbage bytes answering 400 with a
 * parse error — the method validating, not dead).
 * There is NO verified fallback host: Blockfrost,
 * Maestro and Dandelion all demand an API key. A
 * failed read is an unknown balance under the AUD-016
 * discipline, never a fabricated zero. No Upstream endpoint
 * is used anywhere, and no API key exists or is ever
 * embedded.
 */
object CardanoEndpoints {
    const val KOIOS = "https://api.koios.rest/api/v1"

    /** Every Cardano base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(KOIOS)
}
