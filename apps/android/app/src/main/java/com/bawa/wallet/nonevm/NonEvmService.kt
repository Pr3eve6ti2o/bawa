package com.bawa.wallet.nonevm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Bitcoin + Solana data services (B24) — all keyless public APIs:
 * BTC reads/broadcast via mempool.space's esplora API, SOL via the
 * public Solana JSON-RPC, prices via Binance's public tickers.
 * Signing lives in NonEvmSigner (WalletCore); this file is network.
 */
object NonEvmHttp {
    private val client = com.bawa.wallet.net.HouseHttp.client(15, 20)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
        // Price resilience: explicit Accept/User-Agent +
        // typed HTTP failure (MarketHttp), like the other
        // keyless market reads.
        client.newCall(com.bawa.wallet.net.MarketHttp.request(url)).execute().use { resp ->
            com.bawa.wallet.net.MarketHttp.ensureSuccess(
                resp.code, resp.header("Retry-After"), url,
                System.currentTimeMillis(),
            )
            com.bawa.wallet.net.HouseHttp.cappedBodyText(
                resp.body,
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
            ) ?: throw IllegalStateException("Empty response")
        }
    }

    suspend fun postText(url: String, body: String, contentType: String): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .post(body.toRequestBody(contentType.toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    resp.body,
                    com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                ) ?: ""
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}") // SA-05: no raw body
                text
            }
        }

    suspend fun postJson(url: String, body: String): String =
        postText(url, body, "application/json")

    /**
     * POSTs a JSON body whose Content-Type must arrive as
     * exactly "application/json" with no charset suffix.
     * OkHttp's String request body appends "; charset=utf-8"
     * to the media type, which some servers reject — the
     * Aptos fullnode answers 400 web_framework_error
     * ("the Content-Type requested by the client is not
     * supported: application/json; charset=utf-8") to the
     * suffixed form, so the broadcast path posts the body
     * as bytes instead (a ByteArray body carries no
     * charset). Only the Aptos broadcast uses this — the
     * Sui GraphQL endpoint accepts the suffixed form.
     */
    suspend fun postJsonExact(url: String, body: String): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .post(
                    body.toByteArray(Charsets.UTF_8)
                        .toRequestBody("application/json".toMediaType()),
                )
                .build()
            client.newCall(req).execute().use { resp ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    resp.body,
                    com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                ) ?: ""
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}") // SA-05: no raw body
                text
            }
        }

    /**
     * R6 (UPSTREAM-DATA Batch 4d): POSTs raw bytes (the
     * Algorand msgpack transaction and the Cardano CBOR
     * transaction are binary bodies, not text — a String
     * body would corrupt them). The response is read as
     * text; a non-2xx throws with the body's wording.
     */
    suspend fun postBytes(url: String, bytes: ByteArray, contentType: String): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    resp.body,
                    com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                ) ?: ""
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}") // SA-05: no raw body
                text
            }
        }

    fun parse(text: String) = json.parseToJsonElement(text)
}

/**
 * One unspent BTC output, as the signer needs it.
 *
 * JOB5-WAVE2G NE-01: esplora's per-UTXO confirmation status is
 * carried now (it was parsed away, so nothing downstream could
 * filter). [confirmed] defaults to false — an output whose
 * status is unknown is treated as UNCONFIRMED, never assumed
 * confirmed. [isOwnChange] marks an unconfirmed output whose
 * funding transaction spends from this same address (our own
 * change, or a self-transfer): the one unconfirmed class the
 * planner may still spend, mirroring the trust the planner
 * already places in our own change outputs. It defaults to
 * false and is only ever set on positive evidence (see
 * [BtcService.utxos]); any doubt leaves it false and the output
 * is excluded.
 */
data class BtcUtxo(
    val txid: String,
    val vout: Int,
    val valueSats: Long,
    val confirmed: Boolean = false,
    val isOwnChange: Boolean = false,
)

/**
 * JOB5-WAVE2G NE-01: which UTXOs the BTC planner may select.
 * Confirmed outputs are spendable. Unconfirmed outputs are
 * spendable ONLY when they are our own change (funding tx
 * spends from our own address — we cannot RBF/double-spend
 * against ourselves, and the planner's existing change
 * handling already trusts this class). An unconfirmed INCOMING
 * output — someone else's unconfirmed payment to us — is never
 * spendable: its sender can still replace or double-spend it,
 * so a plan built on it can be stranded with no signal.
 * Filtering lives here, at the planning boundary:
 * [NonEvmSigner.planAndSignBtc] applies [spendable] to whatever
 * list it is handed.
 */
object BtcSpendPolicy {

    /**
     * JOB5-WAVE3K NE-05: a txid is a 32-byte hash — exactly
     * 64 hex characters. Anything else (non-hex, short, empty)
     * cannot be encoded by the planner's hexToBytesReversed:
     * a non-hex txid throws there and a short one silently
     * encodes a truncated hash. Fail closed at this seam, in
     * the same style as the confirmation filter below: a
     * malformed txid is simply never spendable, so it is
     * excluded at selection and never reaches the planner.
     * [parseUtxo] itself stays total and carries the txid
     * verbatim (the esplora field defaults are unchanged) —
     * the rejection lives here, at spendability.
     */
    fun isValidTxid(txid: String): Boolean =
        txid.length == 64 && txid.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }

    fun isSpendable(utxo: BtcUtxo): Boolean =
        isValidTxid(utxo.txid) && (utxo.confirmed || utxo.isOwnChange)

    fun spendable(utxos: List<BtcUtxo>): List<BtcUtxo> = utxos.filter(::isSpendable)

    /**
     * Pure parse of one esplora `/address/{addr}/utxo` element.
     * A missing/unparseable `status.confirmed` reads as
     * UNCONFIRMED (unknown ≠ confirmed). [isOwnChange] is
     * supplied by the caller, which alone can know it (it needs
     * the funding transaction); it is meaningless for a
     * confirmed output and is forced off there.
     */
    fun parseUtxo(el: kotlinx.serialization.json.JsonElement, isOwnChange: Boolean = false): BtcUtxo {
        val o = el.jsonObject
        val status = o["status"]?.let { runCatching { it.jsonObject }.getOrNull() }
        val confirmed = status?.get("confirmed")?.jsonPrimitive?.content
            ?.toBooleanStrictOrNull() ?: false
        return BtcUtxo(
            txid = o["txid"]?.jsonPrimitive?.content ?: "",
            vout = o["vout"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            valueSats = o["value"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            confirmed = confirmed,
            isOwnChange = isOwnChange && !confirmed,
        )
    }
}

/**
 * JOB5-WAVE2G NE-02: the AUD-057 unknown-≠-zero discipline for
 * [SolService.tokenAccounts]. Per-program results arrive as
 * [Result]s: a program that failed contributes nothing (the
 * deliberate partial-failure tolerance — the other program's
 * accounts still stand), but if EVERY program failed the read
 * as a whole is UNKNOWN and this throws, exactly as the
 * balance reads in this file throw on a missing figure. An
 * empty list is reserved for its one honest meaning: both
 * programs answered and the address holds no SPL tokens.
 */
object SplTokenAccountResults {
    fun combine(
        programResults: List<Result<List<SplTokenAccount>>>,
    ): List<SplTokenAccount> {
        val successes = programResults.filter { it.isSuccess }
        if (successes.isEmpty()) {
            val cause = programResults.firstOrNull()?.exceptionOrNull()
            throw IllegalStateException(
                "Solana token accounts are unknown: every token-program read failed.",
                cause,
            )
        }
        return successes.flatMap { it.getOrThrow() }
    }
}

/**
 * JOB5-WAVE3K NE-11: the pure parse behind
 * [BtcService.feeRateSatPerVb]. The fee endpoint's
 * `economyFee` used to be read inline inside the suspend
 * network call with a silent `?: 1L` fallback — a garbage or
 * missing figure quietly became 1 sat/vB and nothing could
 * observe, log or test that the fallback had been chosen.
 * The parse now NAMES the choice: [FeeRateResult.Parsed]
 * carries a rate the endpoint actually supplied (floored at
 * [FALLBACK_SAT_PER_VB], exactly as before), and
 * [FeeRateResult.Fallback] carries the fallback rate when
 * the response supplied nothing usable — so the caller can
 * log the substitution and a JVM test can pin it.
 */
object BtcFees {

    /** The floored fallback rate (sat/vB) used when the fee endpoint supplies nothing usable. */
    const val FALLBACK_SAT_PER_VB: Long = 1L

    sealed interface FeeRateResult {
        val rateSatPerVb: Long

        /** The endpoint supplied a usable rate; [rateSatPerVb] is it, floored at the fallback. */
        data class Parsed(override val rateSatPerVb: Long) : FeeRateResult

        /** The endpoint supplied nothing usable; [rateSatPerVb] is the visibly-chosen fallback. */
        data class Fallback(override val rateSatPerVb: Long = FALLBACK_SAT_PER_VB) : FeeRateResult
    }

    /**
     * Pure parse of one mempool.space `/v1/fees/recommended`
     * root object. A present, numeric `economyFee` parses
     * (floored at 1 sat/vB, as before); a missing, null or
     * non-numeric one yields [FeeRateResult.Fallback].
     */
    fun parseEconomyFee(root: kotlinx.serialization.json.JsonObject): FeeRateResult {
        val economy = root["economyFee"]?.let {
            runCatching { it.jsonPrimitive }.getOrNull()
        }?.content?.toLongOrNull()
            ?: return FeeRateResult.Fallback()
        return FeeRateResult.Parsed(maxOf(FALLBACK_SAT_PER_VB, economy))
    }
}

/**
 * B15 wave 2: prevout verification, pure parse seam. A
 * claimed UTXO is verified only when its previous
 * transaction's id is the claimed txid, the claimed vout
 * exists, its value equals the claimed value and its
 * address is the sending address. Anything else is a
 * mismatch, never a pass.
 */
object BtcPrevouts {
    fun matches(
        tx: kotlinx.serialization.json.JsonObject,
        utxo: BtcUtxo,
        fromAddress: String,
    ): Boolean {
        val txid = tx["txid"]?.jsonPrimitive?.content ?: return false
        if (!txid.equals(utxo.txid, ignoreCase = true)) return false
        val vouts = tx["vout"]?.let {
            runCatching { it.jsonArray }.getOrNull()
        } ?: return false
        if (utxo.vout !in vouts.indices) return false
        val prevout = runCatching { vouts[utxo.vout].jsonObject }
            .getOrNull() ?: return false
        val value = prevout["value"]?.jsonPrimitive?.content
            ?.toLongOrNull() ?: return false
        val address = prevout["scriptpubkey_address"]
            ?.jsonPrimitive?.content ?: return false
        return value == utxo.valueSats && address == fromAddress
    }
}

class BtcService(private val baseUrl: String = "https://mempool.space/api") {

    /**
     * B15 wave 2: verify every spendable UTXO against its
     * previous transaction before signing (the web wallet's
     * verifyBtcPrevouts, same rule). Throws on any mismatch
     * or unreadable source — the caller refuses the send
     * rather than signing on indexer-trusted values.
     */
    suspend fun verifyPrevouts(fromAddress: String, utxos: List<BtcUtxo>) {
        val spendable = BtcSpendPolicy.spendable(utxos)
        require(spendable.isNotEmpty()) { "no spendable inputs to verify" }
        val seen = mutableSetOf<String>()
        for (utxo in spendable) {
            require(seen.add(utxo.txid.lowercase() + ":" + utxo.vout)) {
                "duplicate Bitcoin input"
            }
            val tx = NonEvmHttp.parse(
                NonEvmHttp.getText("$baseUrl/tx/${utxo.txid.lowercase()}"),
            ).jsonObject
            require(BtcPrevouts.matches(tx, utxo, fromAddress)) {
                "Bitcoin input could not be verified against its " +
                    "previous transaction"
            }
        }
    }

    /** Confirmed balance in satoshis (funded − spent from chain_stats). */
    suspend fun balanceSats(address: String): BigInteger {
        val root = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/address/$address")).jsonObject
        // AUD-057: a response with no chain_stats is an
        // UNKNOWN balance, not a zero one — the caller's
        // runCatching turns the throw into "no figure",
        // the AUD-016 discipline. (Missing funded/spent
        // fields inside a present chain_stats still read
        // as 0: the stats block itself is the attestation.)
        val stats = root["chain_stats"]?.jsonObject
            ?: throw IllegalStateException("BTC balance response carried no chain_stats")
        val funded = stats["funded_txo_sum"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val spent = stats["spent_txo_sum"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        return BigInteger.valueOf(funded - spent)
    }

    suspend fun utxos(address: String): List<BtcUtxo> {
        val arr = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/address/$address/utxo")).jsonArray
        return arr.map { el ->
            // JOB5-WAVE2G NE-01: confirmation status is carried
            // (BtcSpendPolicy.parseUtxo). For an UNCONFIRMED
            // output we additionally ask whether its funding
            // transaction spends from this address — positive
            // evidence it is our own change. The esplora UTXO
            // payload itself carries no origin, so this costs
            // one /tx read per unconfirmed output and none for
            // confirmed ones; any failure or ambiguity in that
            // read leaves isOwnChange false and the planner
            // excludes the output (doubt = exclude).
            val parsed = BtcSpendPolicy.parseUtxo(el)
            if (parsed.confirmed || parsed.txid.isEmpty()) {
                parsed
            } else {
                parsed.copy(isOwnChange = isOwnFundingTx(address, parsed.txid))
            }
        }.filter { it.txid.isNotEmpty() }
    }

    /**
     * JOB5-WAVE2G NE-01: true only on positive evidence that
     * [txid]'s transaction spends from [address] (a vin prevout
     * belonging to it). Every failure — read error, malformed
     * payload, coinbase input with no prevout — is false.
     */
    private suspend fun isOwnFundingTx(address: String, txid: String): Boolean =
        runCatching {
            val tx = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/tx/$txid")).jsonObject
            val vin = tx["vin"]?.jsonArray ?: return@runCatching false
            vin.any { input ->
                input.jsonObject["prevout"]?.jsonObject
                    ?.get("scriptpubkey_address")?.jsonPrimitive?.content == address
            }
        }.getOrDefault(false)

    /** Recommended fee rate (sat/vB), economy tier, floored at 1. */
    suspend fun feeRateSatPerVb(): Long {
        val root = NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/v1/fees/recommended")).jsonObject
        // JOB5-WAVE3K NE-11: the parse — and its fallback —
        // lives in the pure BtcFees seam; a chosen fallback is
        // logged here, never silently substituted.
        return when (val result = BtcFees.parseEconomyFee(root)) {
            is BtcFees.FeeRateResult.Parsed -> result.rateSatPerVb
            is BtcFees.FeeRateResult.Fallback -> {
                android.util.Log.w(
                    "BtcService",
                    "fee endpoint returned no usable economyFee; " +
                        "using fallback ${result.rateSatPerVb} sat/vB",
                )
                result.rateSatPerVb
            }
        }
    }

    /** Broadcasts a signed raw transaction (hex); returns the txid. */
    suspend fun broadcast(rawTxHex: String): String =
        NonEvmHttp.postText("$baseUrl/tx", rawTxHex, "text/plain").trim()

    /**
     * PR-6 (plan 4.9): one transaction's esplora status —
     * whether it is mined, and in which block. Null when the
     * response carries no status block (BtcConfirmations'
     * rule: no status, no evidence).
     */
    suspend fun txStatus(txid: String): BtcTxStatus? =
        BtcConfirmations.parseStatus(
            NonEvmHttp.parse(NonEvmHttp.getText("$baseUrl/tx/$txid")).jsonObject,
        )

    /** The chain's tip height (esplora's plain-text endpoint). */
    suspend fun tipHeight(): Long =
        NonEvmHttp.getText("$baseUrl/blocks/tip/height").trim().toLong()
}

/**
 * DEEP-FIX (DL-161): the Solana JSON-RPC response rule, pure
 * so it is testable: a present, non-null `error` member fails
 * the call; a JSON-null `error` member is NOT an error
 * (kotlinx gives a non-null JsonNull element for
 * `"error": null`, and reading it with `?.let` threw on every
 * such response); a missing `result` fails the call.
 */
object SolRpcResponse {
    fun resultOrThrow(
        root: kotlinx.serialization.json.JsonObject,
        method: String,
    ): kotlinx.serialization.json.JsonElement {
        root["error"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }
            ?.let { throw IllegalStateException("Solana RPC $method failed: $it") }
        return root["result"]
            ?: throw IllegalStateException("Solana RPC $method: no result")
    }
}

class SolService(private val rpcUrl: String = "https://api.mainnet-beta.solana.com") {

    // AUD-056: the request id was a plain var incremented
    // from concurrent coroutines — lost updates could reuse
    // an id mid-flight. (The register described two such
    // counters; only this one exists in the shipped tree.)
    private val nextId = java.util.concurrent.atomic.AtomicInteger(1)

    private suspend fun rpc(method: String, params: kotlinx.serialization.json.JsonArray): kotlinx.serialization.json.JsonElement {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", nextId.getAndIncrement())
            put("method", method)
            put("params", params)
        }.toString()
        val root = NonEvmHttp.parse(NonEvmHttp.postJson(rpcUrl, body)).jsonObject
        return SolRpcResponse.resultOrThrow(root, method)
    }

    suspend fun balanceLamports(address: String): BigInteger {
        val result = rpc("getBalance", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(address))
        })
        // AUD-057: a missing/unparseable value is an UNKNOWN
        // balance, not zero — the caller's runCatching turns
        // the throw into "no figure" (the AUD-016 discipline).
        val value = result.jsonObject["value"]?.jsonPrimitive?.content
        return value?.toBigIntegerOrNull()
            ?: throw IllegalStateException("Solana getBalance response carried no value")
    }

    suspend fun latestBlockhash(): String {
        val result = rpc("getLatestBlockhash", buildJsonArray {})
        return result.jsonObject["value"]?.jsonObject
            ?.get("blockhash")?.jsonPrimitive?.content
            ?: throw IllegalStateException("No blockhash returned")
    }

    /** Broadcasts a base64-encoded signed transaction; returns the signature. */
    suspend fun sendTransaction(base64Tx: String): String {
        val result = rpc("sendTransaction", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(base64Tx))
            add(buildJsonObject { put("encoding", "base64") })
        })
        return result.jsonPrimitive.content
    }

    // DL-164: requestAirdrop was removed from this production
    // class — it is a devnet/test funding helper, and it now
    // lives in the test tree (androidTest SolTestAirdrop),
    // which is where all of its callers always were.

    /** Polls until the signature confirms or the timeout passes. */
    suspend fun awaitSignature(signature: String, timeoutMillis: Long = 60_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            val result = rpc("getSignatureStatuses", buildJsonArray {
                add(buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(signature)) })
            })
            val status = result.jsonObject["value"]?.jsonArray?.firstOrNull()
            if (status != null && !status.toString().equals("null")) {
                val err = status.jsonObject["err"]
                if (err != null && err.toString() != "null") {
                    throw IllegalStateException("Transaction failed on-chain: $err")
                }
                val confirmation = status.jsonObject["confirmationStatus"]?.jsonPrimitive?.content
                if (confirmation == "confirmed" || confirmation == "finalized") return true
            }
            kotlinx.coroutines.delay(1500)
        }
        return false
    }

    // ---------- G22/G23/G24 additions ----------

    /**
     * All token accounts owned by [owner] across BOTH token
     * programs (classic + Token-2022), jsonParsed. Either program
     * failing yields the other's accounts rather than nothing.
     * JOB5-WAVE2G NE-02: BOTH programs failing is not "holds no
     * tokens" — it is an unknown read, and it throws (the
     * AUD-057 discipline the balance reads in this file already
     * follow), via [SplTokenAccountResults.combine]. Callers
     * that runCatching this call keep their previous holdings,
     * as documented at the ViewModel leg.
     */
    suspend fun tokenAccounts(owner: String): List<SplTokenAccount> {
        val programResults = listOf(SolanaPrograms.TOKEN_B58, SolanaPrograms.TOKEN_2022_B58).map { program ->
            runCatching {
                val result = rpc("getTokenAccountsByOwner", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive(owner))
                    add(buildJsonObject { put("programId", program) })
                    add(buildJsonObject { put("encoding", "jsonParsed") })
                })
                SplTokens.parseTokenAccounts(result)
            }
        }
        return SplTokenAccountResults.combine(programResults)
    }

    /**
     * Batch 3 (minor12h item 5): SPL total supply via
     * getTokenSupply — raw amount + decimals, or null when
     * the mint carries none. Display fact only.
     */
    suspend fun tokenSupply(mint: String): Pair<BigInteger, Int>? {
        val result = rpc("getTokenSupply", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(mint))
        })
        val value = result.jsonObject["value"]?.jsonObject ?: return null
        val amount = value["amount"]?.jsonPrimitive?.content
            ?.toBigIntegerOrNull()?.takeIf { it.signum() > 0 } ?: return null
        val decimals = value["decimals"]?.jsonPrimitive?.content
            ?.toIntOrNull()?.takeIf { it in 0..36 } ?: return null
        return amount to decimals
    }

    /** Raw account data (base64-decoded), or null when the account does not exist. */
    suspend fun accountData(address: String): ByteArray? {
        val result = rpc("getAccountInfo", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(address))
            add(buildJsonObject { put("encoding", "base64") })
        })
        val value = result.jsonObject["value"] ?: return null
        if (value.toString() == "null") return null
        val data = value.jsonObject["data"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content
            ?: return null
        return android.util.Base64.decode(data, android.util.Base64.DEFAULT)
    }

    /**
     * IMPORTEDB8 (R10): raw account data for several addresses in
     * ONE getMultipleAccounts call, in the requested order —
     * null per missing account. The SNS resolver reads the
     * domain registry, its NFT record and both SOL records
     * this way, exactly as the SDK's getMultipleAccountsInfo
     * client call does (the wire method is getMultipleAccounts;
     * the Info-suffixed name answers -32601, verified live).
     */
    suspend fun multipleAccountData(addresses: List<String>): List<ByteArray?> {
        val result = rpc("getMultipleAccounts", buildJsonArray {
            add(buildJsonArray {
                addresses.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
            add(buildJsonObject { put("encoding", "base64") })
        })
        val values = result.jsonObject["value"]?.jsonArray
            ?: throw IllegalStateException("Solana getMultipleAccounts response carried no value")
        return values.map { element ->
            if (element.toString() == "null") {
                null
            } else {
                val data = element.jsonObject["data"]?.jsonArray?.firstOrNull()
                    ?.jsonPrimitive?.content ?: return@map null
                android.util.Base64.decode(data, android.util.Base64.DEFAULT)
            }
        }
    }

    /** One entry of a getTokenLargestAccounts response: the token account and its raw amount. */
    data class TokenLargestAccount(val address: String, val amount: String)

    /**
     * IMPORTEDB8 (R10): the largest token accounts of a mint, in
     * descending amount order — the SNS NFT-owner read
     * (retrieveNftOwnerV2). An empty list means the mint has
     * no holders; a transport failure throws.
     */
    suspend fun tokenLargestAccounts(mint: String): List<TokenLargestAccount> {
        val result = rpc("getTokenLargestAccounts", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(mint))
        })
        val values = result.jsonObject["value"]?.jsonArray
            ?: throw IllegalStateException("Solana getTokenLargestAccounts response carried no value")
        return values.mapNotNull { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val address = obj["address"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val amount = obj["amount"]?.jsonPrimitive?.content ?: return@mapNotNull null
            TokenLargestAccount(address, amount)
        }
    }

    /** A jsonParsed account read (getAccountInfo), or null when missing. */
    suspend fun accountInfoParsed(address: String): kotlinx.serialization.json.JsonElement? {
        val result = rpc("getAccountInfo", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(address))
            add(buildJsonObject { put("encoding", "jsonParsed") })
        })
        val value = result.jsonObject["value"] ?: return null
        if (value.toString() == "null") return null
        return value
    }

    /** Network fee for a compiled message (base64), null when the RPC cannot price it. */
    suspend fun feeForMessage(messageBase64: String): Long? {
        val result = rpc("getFeeForMessage", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(messageBase64))
        })
        return result.jsonObject["value"]?.jsonPrimitive?.content?.toLongOrNull()
    }

    suspend fun minimumBalanceForRentExemption(dataLength: Long): Long {
        val result = rpc("getMinimumBalanceForRentExemption", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(dataLength))
        })
        return result.jsonPrimitive.content.toLong()
    }

    suspend fun blockHeight(): Long {
        val result = rpc("getBlockHeight", buildJsonArray {})
        return result.jsonPrimitive.content.toLong()
    }

    data class EpochInfo(val epoch: Long, val slotIndex: Long, val slotsInEpoch: Long)

    suspend fun epochInfo(): EpochInfo {
        val result = rpc("getEpochInfo", buildJsonArray {})
        val obj = result.jsonObject
        return EpochInfo(
            epoch = obj["epoch"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            slotIndex = obj["slotIndex"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
            slotsInEpoch = obj["slotsInEpoch"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
        )
    }

    /** (numSlots, samplePeriodSecs) pairs for the epoch-timing estimates. */
    suspend fun recentPerformanceSamples(limit: Int = 5): List<Pair<Int, Int>> {
        val result = runCatching {
            rpc("getRecentPerformanceSamples", buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive(limit))
            })
        }.getOrNull() ?: return emptyList()
        return result.jsonArray.mapNotNull { entry ->
            val obj = entry.jsonObject
            val slots = obj["numSlots"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
            val secs = obj["samplePeriodSecs"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
            slots to secs
        }
    }

    suspend fun voteAccounts(): List<ValidatorInfo> {
        val result = rpc("getVoteAccounts", buildJsonArray {})
        return ValidatorPolicy.parseVoteAccounts(result)
    }

    suspend fun stakeMinimumDelegation(): Long {
        val result = rpc("getStakeMinimumDelegation", buildJsonArray {})
        return result.jsonObject["value"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
    }

    /**
     * Stake accounts whose WITHDRAW authority is [authority]:
     * a program-accounts scan filtered server-side by data size
     * and the withdrawer field offset (44) in the stake layout.
     */
    suspend fun stakeAccounts(authority: String): List<StakeAccountInfo> {
        val result = rpc("getProgramAccounts", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(SolanaPrograms.STAKE_B58))
            add(buildJsonObject {
                put("encoding", "jsonParsed")
                put("filters", buildJsonArray {
                    add(buildJsonObject { put("dataSize", StakeInstructions.STAKE_ACCOUNT_SPACE.toInt()) })
                    add(buildJsonObject {
                        put("memcmp", buildJsonObject {
                            put("offset", 44)
                            put("bytes", authority)
                        })
                    })
                })
            })
        })
        return result.jsonArray.mapNotNull { entry ->
            val obj = entry.jsonObject
            val pubkey = obj["pubkey"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val account = obj["account"] ?: return@mapNotNull null
            StakePolicy.parseStakeAccount(pubkey, account)
        }
    }

    /**
     * The StakeHistory sysvar (address = [SolanaPrograms.SYSVAR_STAKE_HISTORY]),
     * parsed by [StakeHistoryPolicy]. Null when the sysvar cannot be
     * read or parsed — callers must treat the withdrawable amount as
     * unknown then, never guess it.
     */
    suspend fun stakeHistory(): Map<Long, StakeHistoryEntry>? {
        // DL-163: the sysvar address has ONE definition —
        // SolanaPrograms.SYSVAR_STAKE_HISTORY (bytes); the
        // base58 form is derived, never duplicated as a
        // second literal that could drift from it.
        val data = accountData(Base58.encode(SolanaPrograms.SYSVAR_STAKE_HISTORY)) ?: return null
        return StakeHistoryPolicy.parseSysvar(data)
    }

    data class EpochScheduleData(
        val slotsPerEpoch: Long,
        val leaderScheduleSlotOffset: Long,
        val warmup: Boolean,
        val firstNormalEpoch: Long,
        val firstNormalSlot: Long,
    ) {
        /** Mirrors `EpochSchedule::get_epoch`. */
        fun epochForSlot(slot: Long): Long {
            // DEEP-FIX (DL-167): a degenerate schedule with
            // slotsPerEpoch == 0 divided by zero on the normal
            // branch and never terminated on the warmup branch
            // (inEpoch collapses to 0). Fail descriptively.
            require(slotsPerEpoch > 0) { "epoch schedule has no slots per epoch" }
            if (slot >= firstNormalSlot) {
                return firstNormalEpoch + (slot - firstNormalSlot) / slotsPerEpoch
            }
            // Warmup epochs double in length from 32 slots each.
            var epoch = 0L
            var slotsSoFar = 0L
            while (true) {
                var inEpoch = 32L
                var e = 0L
                while (e < epoch) {
                    inEpoch = minOf(slotsPerEpoch, inEpoch * 2)
                    e++
                }
                if (slot < slotsSoFar + inEpoch) return epoch
                slotsSoFar += inEpoch
                epoch++
            }
        }
    }

    suspend fun epochSchedule(): EpochScheduleData {
        val result = rpc("getEpochSchedule", buildJsonArray {})
        val obj = result.jsonObject
        fun long(key: String): Long =
            obj[key]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("getEpochSchedule: missing $key")
        return EpochScheduleData(
            slotsPerEpoch = long("slotsPerEpoch"),
            leaderScheduleSlotOffset = long("leaderScheduleSlotOffset"),
            warmup = obj["warmup"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
                ?: throw IllegalStateException("getEpochSchedule: missing warmup"),
            firstNormalEpoch = long("firstNormalEpoch"),
            firstNormalSlot = long("firstNormalSlot"),
        )
    }

    /**
     * The epoch from which the stake program's reduced
     * warmup/cooldown rate (9% instead of 25%) applies: the
     * `reduce_stake_warmup_cooldown` feature's activation slot,
     * converted through the epoch schedule. Null when the feature is
     * not active on this cluster. RPC failures throw — an unreadable
     * feature state must degrade to "unknown", not to an assumed rate.
     */
    suspend fun newWarmupCooldownRateEpoch(): Long? {
        val slot = StakeHistoryPolicy.parseFeatureActivationSlot(
            accountData(StakeHistoryPolicy.NEW_RATE_FEATURE_B58),
        ) ?: return null
        return epochSchedule().epochForSlot(slot)
    }

    data class SimulationOutcome(val error: String?, val logs: List<String>)

    /**
     * Simulates a fully-assembled (possibly unsigned) base64
     * transaction without signature verification. The withdraw flow
     * gates on this: the exact message that would be signed must
     * first be shown to succeed.
     */
    suspend fun simulateTransaction(base64Tx: String): SimulationOutcome {
        val result = rpc("simulateTransaction", buildJsonArray {
            add(kotlinx.serialization.json.JsonPrimitive(base64Tx))
            add(buildJsonObject {
                put("encoding", "base64")
                put("sigVerify", false)
                put("replaceRecentBlockhash", false)
            })
        })
        val value = result.jsonObject["value"]?.jsonObject
            ?: throw IllegalStateException("simulateTransaction: no value")
        val err = value["err"]
        val logs = value["logs"]?.let { logsElement ->
            runCatching {
                logsElement.jsonArray.map { it.jsonPrimitive.content }
            }.getOrDefault(emptyList())
        } ?: emptyList()
        return SimulationOutcome(
            error = if (err == null || err.toString() == "null") null else err.toString(),
            logs = logs,
        )
    }

}

/** Keyless USD spot prices from Binance's public tickers. */
object SpotPrices {
    suspend fun usd(symbolPair: String): BigDecimal? = runCatching {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("https://api.binance.com/api/v3/ticker/price?symbol=$symbolPair"),
        ).jsonObject
        root["price"]?.jsonPrimitive?.content?.toBigDecimalOrNull()
    }.onFailure {
        // Cancellation is not a price failure (house pattern).
        if (it is kotlinx.coroutines.CancellationException) throw it
    }.getOrNull()

    /** Pure parse of the batched ticker/price array shape. */
    fun parsePrices(
        root: kotlinx.serialization.json.JsonArray,
    ): Map<String, BigDecimal> =
        root.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull()
                ?: return@mapNotNull null
            val symbol = obj["symbol"]?.jsonPrimitive?.content
                ?: return@mapNotNull null
            val price = obj["price"]?.jsonPrimitive?.content
                ?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
                ?: return@mapNotNull null
            symbol to price
        }.toMap()

    /**
     * Batch 8 perf: every non-EVM spot in ONE
     * ticker/price?symbols=[...] call. Home settle paid
     * ~25 sequential single-pair calls after ~24
     * sequential balance reads (the ~18s fan-out the
     * refresh comment itself recorded; measured Home
     * Updating 30.4s on the emulator, 19 Dec). A batch
     * failure (one delisted pair 400s the whole array,
     * geo 451) falls back to gated-parallel singles, so
     * failure isolation is never worse than before.
     */
    suspend fun usdBatch(
        symbolPairs: List<String>,
    ): Map<String, BigDecimal> {
        val pairs = symbolPairs.distinct()
        if (pairs.isEmpty()) return emptyMap()
        val batched = runCatching {
            val symbols = pairs.joinToString(",") { "\"$it\"" }
            val encoded = java.net.URLEncoder.encode(
                "[$symbols]", "UTF-8",
            )
            parsePrices(
                NonEvmHttp.parse(
                    NonEvmHttp.getText(
                        "https://api.binance.com/api/v3/ticker/price" +
                            "?symbols=$encoded",
                    ),
                ).jsonArray,
            )
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }.getOrDefault(emptyMap())
        if (batched.isNotEmpty()) return batched
        val gate = kotlinx.coroutines.sync.Semaphore(
            com.bawa.wallet.net.PrivacySplitting.MAX_CONCURRENT,
        )
        return kotlinx.coroutines.coroutineScope {
            val deferreds = pairs.map { pair ->
                async {
                    gate.acquire()
                    try {
                        pair to usd(pair)
                    } finally {
                        gate.release()
                    }
                }
            }
            val results: List<Pair<String, BigDecimal?>> =
                deferreds.map { it.await() }
            results.mapNotNull { (pair, price) ->
                price?.let { pair to it }
            }.toMap()
        }
    }

    // ---- S8: 24h changes, one batched call for all pairs ----

    private val changeCache =
        com.bawa.wallet.prices.ChangeCache<String>()

    /**
     * Pure parse of the Binance 24hr-ticker array shape:
     * symbol -> priceChangePercent. Entries without a parseable
     * percent contribute nothing (no figure, never a guess).
     */
    fun parseChanges24h(root: kotlinx.serialization.json.JsonArray): Map<String, BigDecimal> =
        root.mapNotNull { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val symbol = obj["symbol"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val change = obj["priceChangePercent"]?.jsonPrimitive?.content
                ?.toBigDecimalOrNull() ?: return@mapNotNull null
            symbol to change
        }.toMap()

    /**
     * 24h change percent for [symbolPairs] (e.g. BTCUSDT, SOLUSDT)
     * from ONE batched `ticker/24hr?symbols=[...]` call, cached in
     * memory under the same 5-minute discipline as the EVM changes
     * (see ChangeCache). Failure yields an empty map — the caller
     * shows no figure rather than a stale one.
     */
    suspend fun changesH24(symbolPairs: List<String>): Map<String, BigDecimal> {
        if (symbolPairs.isEmpty()) return emptyMap()
        val key = symbolPairs.toSet()
        changeCache.get(key)?.let { return it }
        val result = runCatching {
            val symbols = symbolPairs.joinToString(",") { "\"$it\"" }
            val encoded = java.net.URLEncoder.encode("[$symbols]", "UTF-8")
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("https://api.binance.com/api/v3/ticker/24hr?symbols=$encoded"),
            ).jsonArray
            parseChanges24h(root)
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }.getOrDefault(emptyMap())
        if (result.isNotEmpty()) changeCache.put(key, result)
        return result
    }
}
