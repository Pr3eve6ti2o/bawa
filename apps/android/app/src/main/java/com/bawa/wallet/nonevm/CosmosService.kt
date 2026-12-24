package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R1 (UPSTREAM-DATA Batch 4a): the Cosmos LCD (REST) client —
 * balances, account number/sequence, broadcast and
 * confirmations for the eight Cosmos chains. All keyless
 * public endpoints (see [CosmosEndpoints]); no Upstream endpoint
 * is used anywhere, and no API key exists or is ever
 * embedded.
 *
 * Failover: GETs try the chain's LCD hosts in order
 * (primary, then fallback where one was verified) and take
 * the first HTTP-200 response that parses; a broadcast
 * retries on a TRANSPORT failure only — a parsed
 * tx_response with a non-zero code is the node's definitive
 * answer and is never retried, and an HTTP-500 gRPC error
 * body (the Celestia shape — see [CosmosParses.
 * parseGrpcRejection]) is the same kind of definitive
 * answer, thrown at once. Every failure mode ends in
 * a throw, which the caller's runCatching turns into an
 * unknown balance / failed send under the AUD-016
 * discipline — never a fabricated zero or a silent success.
 */
class CosmosService(val chain: CosmosChain) {

    private val bases: List<String> = CosmosEndpoints.forChain(chain)

    /** The native balance in the chain's smallest units (see [CosmosParses.parseBalances]). */
    suspend fun balanceBaseUnits(address: String): BigInteger {
        val root = getFirst("/cosmos/bank/v1beta1/balances/$address").jsonObject
        return CosmosParses.parseBalances(root, chain.denom)
    }

    /** The on-chain account (number + sequence) a send must sign with. */
    suspend fun account(address: String): CosmosAccount {
        val root = getFirst("/cosmos/auth/v1beta1/accounts/$address").jsonObject
        return CosmosParses.parseAccount(root)
    }

    /**
     * Broadcasts a signed TxRaw (base64) in BROADCAST_MODE_
     * SYNC; returns the transaction hash (uppercase hex).
     * Throws with the node's raw_log when the node rejects
     * the transaction (code != 0) — that rejection is the
     * caller's proof the endpoint is live, and the wording
     * is the node's own.
     */
    suspend fun broadcast(txBytesBase64: String): String {
        val body = """{"tx_bytes":"$txBytesBase64","mode":"BROADCAST_MODE_SYNC"}"""
        val root = postFirst("/cosmos/tx/v1beta1/txs", body).jsonObject
        return CosmosParses.parseBroadcast(root)
    }

    /** One transaction's on-chain status, or null when the LCD has no record of it yet. */
    suspend fun txStatus(txHash: String): CosmosTxStatus? = runCatching {
        val root = getFirst("/cosmos/tx/v1beta1/txs/$txHash").jsonObject
        CosmosParses.parseTxStatus(root)
    }.getOrNull()

    /** The chain's tip height (latest block header). */
    suspend fun tipHeight(): Long {
        val root = getFirst("/cosmos/base/tendermint/v1beta1/blocks/latest").jsonObject
        return CosmosParses.parseTipHeight(root)
    }

    /**
     * IMPORTEDB8 (R11): the address's staking delegations on this
     * chain (validator + bonded amount in base units), read
     * from the staking module. An empty list is the chain's
     * own attestation that nothing is delegated; a transport
     * or parse failure throws (the caller marks the chain
     * failed — never a fabricated empty).
     */
    suspend fun delegations(address: String): List<CosmosDelegation> {
        val root = getFirst("/cosmos/staking/v1beta1/delegations/$address").jsonObject
        return CosmosParses.parseDelegations(root, chain.denom)
    }

    /**
     * IMPORTEDB8 (R11): the address's claimable staking rewards
     * total in base units (decimal — the distribution module
     * accrues fractional base units). Same failure discipline
     * as [delegations].
     */
    suspend fun stakingRewards(address: String): java.math.BigDecimal {
        val root = getFirst("/cosmos/distribution/v1beta1/delegators/$address/rewards")
            .jsonObject
        return CosmosParses.parseRewardsTotal(root, chain.denom)
    }

    /**
     * OP-R11-ACTIONS: the chain's bonded validators for
     * the staking picker (operator address, moniker,
     * bonded tokens, commission rate). One page of 500 —
     * every supported chain's bonded set is far smaller;
     * a truncated page throws (unknown, never a partial
     * picker presented as complete), the parseDelegations
     * discipline. Unsupported kinds (RUNE/CACAO/NOBLE —
     * see CosmosStaking) refuse before any request.
     */
    suspend fun validators(): List<CosmosValidator> {
        require(CosmosStakingPolicy.isSupported(chain)) {
            "Staking isn't available for ${chain.symbol} in this wallet."
        }
        val root = getFirst(
            "/cosmos/staking/v1beta1/validators" +
                "?status=BOND_STATUS_BONDED&pagination.limit=500",
        ).jsonObject
        return CosmosParses.parseValidators(root)
    }

    /**
     * OP-R11-ACTIONS: claimable rewards per validator
     * (the claim transaction's input list), in decimal
     * base units, positive entries only. Same failure
     * discipline as [delegations]: a missing array throws,
     * never a fabricated "nothing to claim".
     */
    suspend fun rewardsByValidator(address: String): List<CosmosValidatorReward> {
        val root = getFirst("/cosmos/distribution/v1beta1/delegators/$address/rewards")
            .jsonObject
        return CosmosParses.parseRewardsByValidator(root, chain.denom)
    }

    /**
     * OP-R11-ACTIONS: the address's unbonding delegations
     * (validator + amount still locked + completion time
     * per entry) — the state an undelegate leaves behind.
     * Same failure discipline as [delegations].
     */
    suspend fun unbondingDelegations(address: String): List<CosmosUnbonding> {
        val root = getFirst(
            "/cosmos/staking/v1beta1/delegators/$address/unbonding_delegations",
        ).jsonObject
        return CosmosParses.parseUnbondingDelegations(root)
    }

    /**
     * OP-R11-ACTIONS: polls [txStatus] until the
     * transaction is included (height > 0) or [attempts]
     * polls are exhausted. Returns the included status —
     * including a non-zero code, which is the chain's
     * definitive execution failure for the caller to word
     * plainly — or null on timeout (still settling; the
     * caller says so, never "failed"). Broadcast itself
     * stays [broadcast]; this only watches.
     */
    suspend fun awaitTxStatus(
        txHash: String,
        attempts: Int = 30,
        delayMillis: Long = 2_000L,
    ): CosmosTxStatus? {
        repeat(attempts.coerceAtLeast(1)) { attempt ->
            val status = txStatus(txHash)
            if (status != null && status.height > 0L) return status
            if (attempt < attempts - 1) kotlinx.coroutines.delay(delayMillis)
        }
        return null
    }

    /**
     * Confirmations for a broadcast transaction: tip minus
     * inclusion height plus one. Null whenever the count
     * cannot be derived (an unreadable status, a tx with no
     * inclusion height, an unreadable tip) — the caller
     * renders no line, never a guessed figure (the PR-6 rule
     * the UTXO confirmations already follow).
     */
    suspend fun confirmations(txHash: String): Long? {
        val status = txStatus(txHash) ?: return null
        if (status.height <= 0L) return null
        val tip = runCatching { tipHeight() }.getOrNull() ?: return null
        return (tip - status.height + 1).coerceAtLeast(0L)
    }

    /** GETs [path] from the first LCD host that answers HTTP 200. */
    private suspend fun getFirst(path: String): kotlinx.serialization.json.JsonElement {
        var lastError: Throwable? = null
        for (base in bases) {
            try {
                return NonEvmHttp.parse(NonEvmHttp.getText("$base$path"))
            } catch (e: Throwable) {
                // RETEST10H R-04: cancellation is not a dead host.
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
            }
        }
        throw IllegalStateException(
            "Cosmos LCD ${chain.kind} unreachable at ${bases.size} host(s)",
            lastError,
        )
    }

    /** POSTs [body] to the first LCD host that accepts it (transport failures only). */
    private suspend fun postFirst(
        path: String,
        body: String,
    ): kotlinx.serialization.json.JsonElement {
        var lastError: Throwable? = null
        for (base in bases) {
            try {
                return NonEvmHttp.parse(NonEvmHttp.postJson("$base$path", body))
            } catch (e: Throwable) {
                // RETEST10H R-04: never re-POST after cancellation.
                if (e is kotlinx.coroutines.CancellationException) throw e
                // A parsed node rejection arrives as an
                // HTTP-200 body (handled by the caller), so
                // anything thrown here is USUALLY a transport
                // failure and the next host may serve — with
                // one exception: some LCDs answer a
                // transaction the node cannot decode with
                // HTTP 500 and a gRPC error body
                // ({"code":2,"message":"…tx parse error…"})
                // instead of the tx_response envelope. That
                // is the node DEFINITIVELY rejecting the
                // transaction, not a dead host: it is thrown
                // at once, never failed over (the second host
                // would answer the same way). Verified live
                // 9 Dec 2026 on both Celestia LCDs.
                grpcRejection(e)?.let { throw it }
                lastError = e
            }
        }
        throw IllegalStateException(
            "Cosmos LCD ${chain.kind} broadcast unreachable at ${bases.size} host(s)",
            lastError,
        )
    }

    /**
     * The node rejection hidden inside an HTTP-500 throw from
     * [NonEvmHttp.postText] ("HTTP 500: {\"code\":2,
     * \"message\":\"…\"}"), or null when the throw is not that
     * shape. Only HTTP 500 counts: other statuses (a 429, a
     * proxy 502) stay transport failures and fail over.
     */
    private fun grpcRejection(e: Throwable): IllegalStateException? {
        val message = e.message ?: return null
        if (!message.startsWith("HTTP 500: ")) return null
        return CosmosParses.parseGrpcRejection(message.removePrefix("HTTP 500: ").trim())
            ?.let { IllegalStateException(it) }
    }
}

/** The on-chain account a Cosmos send signs with. */
data class CosmosAccount(val accountNumber: Long, val sequence: Long)

/** One transaction's inclusion state on a Cosmos chain. */
data class CosmosTxStatus(val height: Long, val code: Long, val txHash: String)

/** IMPORTEDB8 (R11): one staking delegation — validator + bonded base units. */
data class CosmosDelegation(val validatorAddress: String, val rawAmount: BigInteger)

/**
 * OP-R11-ACTIONS: one bonded validator for the picker.
 * [commissionRate] is the fraction (0.05 = 5%) or null
 * when the response carried none — rendered as unknown,
 * never as 0%. [tokensBaseUnits] is total bonded stake.
 */
data class CosmosValidator(
    val operatorAddress: String,
    val moniker: String,
    val tokensBaseUnits: BigInteger,
    val commissionRate: java.math.BigDecimal?,
    val jailed: Boolean,
)

/** OP-R11-ACTIONS: claimable rewards at one validator, decimal base units. */
data class CosmosValidatorReward(
    val validatorAddress: String,
    val rawAmount: java.math.BigDecimal,
)

/**
 * OP-R11-ACTIONS: one unbonding entry — amount still
 * locked until [completionTime] (the chain's RFC 3339
 * string, carried verbatim for the caller to format).
 */
data class CosmosUnbonding(
    val validatorAddress: String,
    val rawAmount: BigInteger,
    val completionTime: String,
)

/**
 * The pure parses behind [CosmosService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4a-cosmos.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown, never
 * zero) except [parseBalances]' absent-denom case, where a
 * present balances array IS the attestation that the
 * address holds none of that denom.
 */
object CosmosParses {

    /**
     * The balance of [denom] from a bank balances response.
     * A missing `balances` array is UNKNOWN (throws); a
     * present array without the denom is zero; a present
     * array WITH a next_key and no denom is UNKNOWN (the
     * page is truncated — the denom may sit on a later page).
     */
    fun parseBalances(root: JsonObject, denom: String): BigInteger {
        val balances = root["balances"]?.jsonArray
            ?: throw IllegalStateException("Cosmos balances response carried no balances array")
        for (el in balances) {
            val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
            if (obj["denom"]?.jsonPrimitive?.content == denom) {
                return obj["amount"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                    ?: throw IllegalStateException("Cosmos balance for $denom carried no amount")
            }
        }
        val nextKey = root["pagination"]?.jsonObject?.get("next_key")
        if (nextKey != null && nextKey.toString() != "null") {
            throw IllegalStateException("Cosmos balances page truncated before $denom")
        }
        return BigInteger.ZERO
    }

    /** The account number + sequence from an auth account response. */
    fun parseAccount(root: JsonObject): CosmosAccount {
        val account = root["account"]?.jsonObject
            ?: throw IllegalStateException("Cosmos account response carried no account")
        val number = account["account_number"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos account carried no account_number")
        val sequence = account["sequence"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos account carried no sequence")
        return CosmosAccount(accountNumber = number, sequence = sequence)
    }

    /**
     * The transaction hash from a broadcast response. A
     * non-zero code throws with the node's raw_log — the
     * rejection IS the live proof, and its wording is the
     * node's own, never rewritten.
     */
    fun parseBroadcast(root: JsonObject): String {
        val response = root["tx_response"]?.jsonObject
            ?: throw IllegalStateException("Cosmos broadcast response carried no tx_response")
        val code = response["code"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos broadcast response carried no code")
        if (code != 0L) {
            val log = response["raw_log"]?.jsonPrimitive?.content ?: "node rejected the transaction"
            throw IllegalStateException("Cosmos broadcast rejected (code $code): $log")
        }
        return response["txhash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Cosmos broadcast response carried no txhash")
    }

    /**
     * The node rejection inside an HTTP-500 gRPC error body
     * ({"code":2,"message":"codespace sdk code 2: tx parse
     * error: …"}), or null when the body is not that shape.
     * Some LCDs answer a transaction the node cannot decode
     * this way instead of the tx_response envelope (verified
     * live 9 Dec 2026 on both Celestia LCDs) — the message
     * is the node's own wording, and the rejection is a
     * live-endpoint proof, not a transport failure.
     */
    fun parseGrpcRejection(body: String): String? {
        val root = runCatching { NonEvmHttp.parse(body).jsonObject }.getOrNull()
            ?: return null
        val text = root["message"]?.jsonPrimitive?.content ?: return null
        val code = root["code"]?.jsonPrimitive?.content ?: "?"
        return "Cosmos broadcast rejected (HTTP 500, gRPC code $code): $text"
    }

    /** The inclusion state from a tx query response. */
    fun parseTxStatus(root: JsonObject): CosmosTxStatus {
        val tx = root["tx_response"]?.jsonObject
            ?: throw IllegalStateException("Cosmos tx response carried no tx_response")
        val height = tx["height"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos tx response carried no height")
        val code = tx["code"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos tx response carried no code")
        val hash = tx["txhash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Cosmos tx response carried no txhash")
        return CosmosTxStatus(height = height, code = code, txHash = hash)
    }

    /** The tip height from a latest-block response. */
    fun parseTipHeight(root: JsonObject): Long {
        val height = root["block"]?.jsonObject
            ?.get("header")?.jsonObject
            ?.get("height")?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Cosmos latest-block response carried no height")
        return height
    }

    /**
     * IMPORTEDB8 (R11): the delegations from a staking
     * delegations response, filtered to [denom] (the chain's
     * staking denom — an entry in any other denom is not the
     * native staking position and is excluded, never summed
     * in). A missing `delegation_responses` array is UNKNOWN
     * (throws); a truncated page (next_key present) is
     * UNKNOWN too, the parseBalances rule. An entry without
     * a validator or amount throws — a half-read delegation
     * must not render as a figure.
     */
    fun parseDelegations(root: JsonObject, denom: String): List<CosmosDelegation> {
        val responses = root["delegation_responses"]?.jsonArray
            ?: throw IllegalStateException(
                "Cosmos delegations response carried no delegation_responses array",
            )
        val nextKey = root["pagination"]?.jsonObject?.get("next_key")
        if (nextKey != null && nextKey.toString() != "null") {
            throw IllegalStateException("Cosmos delegations page truncated")
        }
        val delegations = mutableListOf<CosmosDelegation>()
        for (el in responses) {
            val obj = el.jsonObject
            val balance = obj["balance"]?.jsonObject
                ?: throw IllegalStateException("Cosmos delegation carried no balance")
            if (balance["denom"]?.jsonPrimitive?.content != denom) continue
            val validator = obj["delegation"]?.jsonObject
                ?.get("validator_address")?.jsonPrimitive?.content
                ?: throw IllegalStateException("Cosmos delegation carried no validator")
            val amount = balance["amount"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                ?: throw IllegalStateException("Cosmos delegation carried no amount")
            delegations += CosmosDelegation(validator, amount)
        }
        return delegations
    }

    /**
     * IMPORTEDB8 (R11): the claimable rewards total for [denom]
     * from a distribution rewards response, in decimal base
     * units. A missing `total` array is UNKNOWN (throws); a
     * present array without the denom is zero (the
     * parseBalances attestation rule).
     */
    fun parseRewardsTotal(root: JsonObject, denom: String): java.math.BigDecimal {
        val total = root["total"]?.jsonArray
            ?: throw IllegalStateException("Cosmos rewards response carried no total array")
        for (el in total) {
            val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
            if (obj["denom"]?.jsonPrimitive?.content == denom) {
                return obj["amount"]?.jsonPrimitive?.content?.toBigDecimalOrNull()
                    ?: throw IllegalStateException("Cosmos rewards for $denom carried no amount")
            }
        }
        return java.math.BigDecimal.ZERO
    }

    /**
     * OP-R11-ACTIONS: the bonded validators from a staking
     * validators response. A missing `validators` array or
     * a truncated page is UNKNOWN (throws). An entry
     * without an operator address or token figure throws —
     * a half-read validator must not reach the picker.
     * Moniker falls back to the operator address (a name
     * is display, not a figure); commission is null when
     * absent, never a fabricated 0%.
     */
    fun parseValidators(root: JsonObject): List<CosmosValidator> {
        val validators = root["validators"]?.jsonArray
            ?: throw IllegalStateException(
                "Cosmos validators response carried no validators array",
            )
        val nextKey = root["pagination"]?.jsonObject?.get("next_key")
        if (nextKey != null && nextKey.toString() != "null") {
            throw IllegalStateException("Cosmos validators page truncated")
        }
        return validators.map { el ->
            val obj = el.jsonObject
            val operator = obj["operator_address"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Cosmos validator carried no operator_address")
            val tokens = obj["tokens"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                ?: throw IllegalStateException("Cosmos validator carried no tokens")
            val moniker = obj["description"]?.jsonObject
                ?.get("moniker")?.jsonPrimitive?.content
                ?.takeIf { it.isNotBlank() } ?: operator
            val commission = obj["commission"]?.jsonObject
                ?.get("commission_rates")?.jsonObject
                ?.get("rate")?.jsonPrimitive?.content?.toBigDecimalOrNull()
            val jailed = obj["jailed"]?.jsonPrimitive?.content == "true"
            CosmosValidator(operator, moniker, tokens, commission, jailed)
        }
    }

    /**
     * OP-R11-ACTIONS: per-validator claimable rewards for
     * [denom] from a distribution rewards response,
     * positive entries only (a zero entry is not a claim
     * target). A missing `rewards` array is UNKNOWN
     * (throws); an entry in another denom is excluded,
     * never summed in; an entry without a validator or
     * amount throws.
     */
    fun parseRewardsByValidator(
        root: JsonObject,
        denom: String,
    ): List<CosmosValidatorReward> {
        val rewards = root["rewards"]?.jsonArray
            ?: throw IllegalStateException("Cosmos rewards response carried no rewards array")
        val out = mutableListOf<CosmosValidatorReward>()
        for (el in rewards) {
            val obj = el.jsonObject
            val coins = obj["reward"]?.jsonArray
                ?: throw IllegalStateException("Cosmos reward entry carried no reward array")
            for (coinEl in coins) {
                val coin = runCatching { coinEl.jsonObject }.getOrNull() ?: continue
                if (coin["denom"]?.jsonPrimitive?.content != denom) continue
                val validator = obj["validator_address"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException("Cosmos reward entry carried no validator")
                val amount = coin["amount"]?.jsonPrimitive?.content?.toBigDecimalOrNull()
                    ?: throw IllegalStateException("Cosmos reward entry carried no amount")
                if (amount.signum() > 0) out += CosmosValidatorReward(validator, amount)
            }
        }
        return out
    }

    /**
     * OP-R11-ACTIONS: unbonding entries from a staking
     * unbonding-delegations response, flattened per entry
     * (one validator can hold several). A missing
     * `unbonding_responses` array or a truncated page is
     * UNKNOWN (throws); an entry without a balance or
     * completion time throws.
     */
    fun parseUnbondingDelegations(root: JsonObject): List<CosmosUnbonding> {
        val responses = root["unbonding_responses"]?.jsonArray
            ?: throw IllegalStateException(
                "Cosmos unbonding response carried no unbonding_responses array",
            )
        val nextKey = root["pagination"]?.jsonObject?.get("next_key")
        if (nextKey != null && nextKey.toString() != "null") {
            throw IllegalStateException("Cosmos unbonding page truncated")
        }
        val out = mutableListOf<CosmosUnbonding>()
        for (el in responses) {
            val obj = el.jsonObject
            val validator = obj["validator_address"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Cosmos unbonding entry carried no validator")
            val entries = obj["entries"]?.jsonArray
                ?: throw IllegalStateException("Cosmos unbonding entry carried no entries")
            for (entryEl in entries) {
                val entry = entryEl.jsonObject
                val balance = entry["balance"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                    ?: throw IllegalStateException("Cosmos unbonding entry carried no balance")
                val completion = entry["completion_time"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException(
                        "Cosmos unbonding entry carried no completion_time",
                    )
                out += CosmosUnbonding(validator, balance, completion)
            }
        }
        return out
    }
}
