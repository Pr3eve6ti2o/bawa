package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.math.BigInteger

/**
 * W2C1 — speed-up / cancel-by-replacement: the pure core.
 *
 * A pending EVM transaction is replaced by a second transaction
 * from the same account with the SAME nonce and a higher fee;
 * the network mines at most one of them. Everything here is a
 * function of the original transaction's own on-chain record
 * (eth_getTransactionByHash) — never of remembered UI state.
 *
 * The finality machine (TxFinalityPolicy) is NOT touched by
 * this feature: it stays per-hash and frozen. Supersession is
 * a record layer above it ([SupersedeLink]) plus presentation
 * composition ([ReplacementPolicy.compose]). Nothing here ever
 * produces the label "Dropped" (G18's rule): a losing attempt
 * is "Replaced" — a fact about what the user did.
 */

enum class ReplacementKind { SPEED_UP, CANCEL }

/** The original transaction, as read from the node's own record. */
data class OriginalTxRecord(
    val hash: String,
    val from: String,
    /** Null only for a contract-creation record — never ours. */
    val to: String?,
    val value: BigInteger,
    /** Calldata, 0x-prefixed ("0x" for a plain transfer). */
    val input: String,
    val nonce: BigInteger,
    val gasLimit: BigInteger,
    val maxFeePerGas: BigInteger,
    val maxPriorityFeePerGas: BigInteger,
    /** The record's type field, verbatim ("0x2" for EIP-1559). */
    val type: String?,
    /** The block the record was mined in, when it has been. */
    val blockNumber: BigInteger?,
)

/** Why a replacement may or may not be built for an intent. */
enum class ReplacementEligibility {
    ELIGIBLE,

    /** §5.1: the node doesn't hold the record. The intent stays
     *  pending — eviction is not proof of death. */
    NOT_FOUND,

    /** §5.4: the mined nonce count has passed the original's
     *  nonce, so the number is already used. The intent is NOT
     *  auto-closed on this inference. */
    NONCE_CONSUMED,

    /** §5.5: not ours, not type-2, or already mined — fail
     *  closed to today's behaviour, no explanation surface. */
    NOT_ELIGIBLE,
}

object ReplacementPolicy {

    /** The only finality state that permits either action (§4). */
    fun permits(state: TxFinalityState): Boolean = state == TxFinalityState.PENDING

    /**
     * Parses a getTransactionByHash result. Returns null when
     * the node doesn't know the hash (result null / not an
     * object) or when any field the replacement is built from
     * is missing or unparseable — a partial record builds
     * nothing (§5.5's fail-closed direction).
     */
    fun parseRecord(hash: String, obj: JsonObject?): OriginalTxRecord? {
        if (obj == null) return null
        fun str(name: String): String? =
            (obj[name] as? JsonPrimitive)?.contentOrNull
        fun quantity(name: String): BigInteger? =
            str(name)?.let { runCatching { Hex.parseQuantity(it) }.getOrNull() }
        val from = str("from") ?: return null
        val value = quantity("value") ?: return null
        val nonce = quantity("nonce") ?: return null
        val gasLimit = quantity("gas") ?: return null
        val maxFee = quantity("maxFeePerGas") ?: return null
        val maxPriority = quantity("maxPriorityFeePerGas") ?: return null
        return OriginalTxRecord(
            hash = hash,
            from = from,
            to = str("to"),
            value = value,
            input = str("input") ?: "0x",
            nonce = nonce,
            gasLimit = gasLimit,
            maxFeePerGas = maxFee,
            maxPriorityFeePerGas = maxPriority,
            type = str("type"),
            blockNumber = str("blockNumber")?.let {
                runCatching { Hex.parseQuantity(it) }.getOrNull()
            },
        )
    }

    /** §3.1 eligibility, checked fresh at review open. */
    fun eligibility(
        record: OriginalTxRecord?,
        currentAddress: String,
        minedNonce: BigInteger,
    ): ReplacementEligibility = when {
        record == null -> ReplacementEligibility.NOT_FOUND
        !record.from.equals(currentAddress, ignoreCase = true) ->
            ReplacementEligibility.NOT_ELIGIBLE
        record.type != "0x2" -> ReplacementEligibility.NOT_ELIGIBLE
        record.to == null -> ReplacementEligibility.NOT_ELIGIBLE
        // Already mined: the nonce is consumed by the original
        // itself; the finality machine presents its outcome.
        record.blockNumber != null -> ReplacementEligibility.NOT_ELIGIBLE
        minedNonce > record.nonce -> ReplacementEligibility.NONCE_CONSUMED
        else -> ReplacementEligibility.ELIGIBLE
    }

    /**
     * The node-acceptance floor (§3.3): each fee field must
     * clear +10% over the original's, rounded UP — a floor that
     * rounds down is a floor the mempool rejects.
     */
    fun bumpFloor(field: BigInteger): BigInteger =
        (field * BigInteger.valueOf(11) + BigInteger.valueOf(9)) / BigInteger.TEN

    /**
     * The replacement's fee target, per field (§3.3):
     * max(the bump floor, the FeeOracle FAST quote). Returns
     * (maxFeePerGas, maxPriorityFeePerGas).
     */
    fun targetFees(
        original: OriginalTxRecord,
        fastQuote: FeeQuote,
    ): Pair<BigInteger, BigInteger> =
        maxOf(bumpFloor(original.maxFeePerGas), fastQuote.maxFeePerGas) to
            maxOf(bumpFloor(original.maxPriorityFeePerGas), fastQuote.maxPriorityFeePerGas)

    /**
     * AUD-015: the original transaction re-expressed as an
     * intent, solely so its L1 data fee can be priced through
     * the same estimator the replacement uses — the review's
     * "fee of the current attempt" must include the original's
     * L1 component on OP-stack chains, not silently zero it.
     * Never signed or sent. (A contract-creation record has no
     * `to`; the sender stands in — the estimator prices the
     * envelope, and creation records are never ours anyway.)
     */
    fun originalIntent(chainId: Long, original: OriginalTxRecord): TxIntent = TxIntent(
        chainId = chainId,
        from = original.from,
        to = original.to ?: original.from,
        value = original.value,
        data = Hex.hexToBytes(original.input),
        nonce = original.nonce,
        gasLimit = original.gasLimit,
        maxPriorityFeePerGas = original.maxPriorityFeePerGas,
        maxFeePerGas = original.maxFeePerGas,
    )

    /** The replacement intent (§3.2), before its L1 fee is priced. */
    fun buildIntent(
        chainId: Long,
        original: OriginalTxRecord,
        kind: ReplacementKind,
        maxFeePerGas: BigInteger,
        maxPriorityFeePerGas: BigInteger,
    ): TxIntent = when (kind) {
        ReplacementKind.SPEED_UP -> TxIntent(
            chainId = chainId,
            from = original.from,
            // DEEP-FIX (DL-183): a creation record has no `to`;
            // a speed-up of one cannot be expressed as an
            // intent (TxIntent.to is non-null), so refuse
            // descriptively instead of crashing on `!!`.
            to = requireNotNull(original.to) {
                "a speed-up needs the original transaction's recipient"
            },
            value = original.value,
            data = Hex.hexToBytes(original.input),
            nonce = original.nonce,
            gasLimit = original.gasLimit,
            maxPriorityFeePerGas = maxPriorityFeePerGas,
            maxFeePerGas = maxFeePerGas,
        )
        ReplacementKind.CANCEL -> TxIntent(
            chainId = chainId,
            from = original.from,
            to = original.from,
            value = BigInteger.ZERO,
            data = ByteArray(0),
            nonce = original.nonce,
            gasLimit = BigInteger.valueOf(21_000),
            maxPriorityFeePerGas = maxPriorityFeePerGas,
            maxFeePerGas = maxFeePerGas,
        )
    }

    /**
     * §3.4 sufficiency, mirroring prepare's arithmetic and its
     * wording pattern. Null when the balance covers the
     * replacement's worst case.
     */
    fun sufficiencyError(
        kind: ReplacementKind,
        balance: BigInteger,
        intent: TxIntent,
        l1Fee: BigInteger?,
    ): String? {
        val gasFee = intent.gasLimit * intent.maxFeePerGas
        // AUD-063: an unknown L1 fee (null) joins the check as
        // no add-on — it cannot be checked against — and adds
        // no wording; a known fee behaves exactly as before.
        val l1Known = l1Fee ?: BigInteger.ZERO
        val l1Part = if (l1Known.signum() > 0) " + $l1Known wei L1 fee" else ""
        return when (kind) {
            ReplacementKind.SPEED_UP -> {
                if (balance >= intent.value + gasFee + l1Known) {
                    null
                } else {
                    "Insufficient balance: need value ${intent.value} + up to $gasFee wei fees$l1Part, have $balance wei."
                }
            }
            ReplacementKind.CANCEL -> {
                if (balance >= gasFee + l1Known) {
                    null
                } else {
                    "Insufficient balance: need up to $gasFee wei fees$l1Part, have $balance wei."
                }
            }
        }
    }

    // ---------- outcome composition (presentation layer) ----------

    /** What the result layer should present for an intent. */
    enum class IntentPresentation {
        /** Nothing in the chain has settled: keep presenting the
         *  tracked hash's own finality state. */
        TRACK_OWN,

        /** A payment link (the original or a speed-up) confirmed. */
        CONFIRMED,

        /** The cancel link confirmed: the payment is cancelled. */
        CANCELLED,

        /** The tracked hash is a replacement and the ORIGINAL
         *  confirmed first (§5.3's sentence, not a plain confirm). */
        ORIGINAL_FIRST,
    }

    /**
     * Composes the intent's presentation from the per-hash
     * finality states of its whole chain. The winner is the
     * first chain hash (in chain order) holding a CONFIRMED
     * state; non-CONFIRMED terminal states on other links do
     * not compose (the tracked hash's own machine presents
     * those when it is the tracked one).
     */
    fun compose(
        trackedHash: String,
        links: List<SupersedeLink>,
        states: Map<String, TxFinalityState>,
    ): Pair<IntentPresentation, String?> {
        val root = SupersedeLinks.rootOf(links, trackedHash)
        val chain = SupersedeLinks.chainHashes(links, root)
        val winner = chain.firstOrNull {
            states[it.lowercase()] == TxFinalityState.CONFIRMED
        } ?: return IntentPresentation.TRACK_OWN to null
        return when {
            SupersedeLinks.kindOf(links, winner) == ReplacementKind.CANCEL ->
                IntentPresentation.CANCELLED to winner
            winner.equals(root, ignoreCase = true) &&
                !trackedHash.equals(root, ignoreCase = true) ->
                IntentPresentation.ORIGINAL_FIRST to winner
            else -> IntentPresentation.CONFIRMED to winner
        }
    }
}

/**
 * One supersession link (§7): [oldHash] was replaced by
 * [newHash] at [millis], by a speed-up or a cancel. Stored as
 * prefs entries `oldHash|newHash|millis|kind` in the set
 * `supersede_links_<chainId>` — additive state in the
 * pending-intent record's own pattern; no Room migration.
 */
data class SupersedeLink(
    val oldHash: String,
    val newHash: String,
    val millis: Long,
    val kind: ReplacementKind,
)

object SupersedeLinks {

    fun encode(link: SupersedeLink): String =
        "${link.oldHash.lowercase()}|${link.newHash.lowercase()}|${link.millis}|${link.kind.name}"

    /** Parses the stored set; malformed entries are dropped,
     *  never guessed at. */
    fun parse(entries: Collection<String>): List<SupersedeLink> =
        entries.mapNotNull { entry ->
            val parts = entry.split('|')
            if (parts.size != 4) return@mapNotNull null
            val millis = parts[2].toLongOrNull() ?: return@mapNotNull null
            val kind = runCatching { ReplacementKind.valueOf(parts[3]) }.getOrNull()
                ?: return@mapNotNull null
            if (parts[0].isEmpty() || parts[1].isEmpty()) return@mapNotNull null
            SupersedeLink(parts[0], parts[1], millis, kind)
        }

    /** The intent's root: walk the links backwards from [hash]. */
    fun rootOf(links: List<SupersedeLink>, hash: String): String {
        var current = hash.lowercase()
        val byNew = links.associateBy { it.newHash.lowercase() }
        val visited = mutableSetOf<String>()
        while (true) {
            val link = byNew[current] ?: return current
            // AUD-065: a corrupt link cycle (A replaced B, B
            // replaced A) walked this loop forever — the
            // links are user-device state, corruptible like
            // any prefs value. chainHashes below already
            // guards its own walk; rootOf stops at the first
            // repeat the same way.
            if (!visited.add(current)) return current
            current = link.oldHash.lowercase()
        }
    }

    /** Root first, then each attempt in broadcast order. */
    fun chainHashes(links: List<SupersedeLink>, root: String): List<String> {
        val byOld = links.associateBy { it.oldHash.lowercase() }
        val chain = mutableListOf(root.lowercase())
        while (true) {
            val next = byOld[chain.last()]?.newHash?.lowercase() ?: return chain
            if (next in chain) return chain // a corrupt cycle ends the walk
            chain += next
        }
    }

    /** The chain's live (latest) attempt. */
    fun liveAttempt(links: List<SupersedeLink>, root: String): String =
        chainHashes(links, root).last()

    /** How [hash] entered its chain: the root has no kind (it is
     *  the original payment); every later link carries its kind. */
    fun kindOf(links: List<SupersedeLink>, hash: String): ReplacementKind? =
        links.firstOrNull { it.newHash.equals(hash, ignoreCase = true) }?.kind

    /** Every distinct intent root present in [links]. */
    fun roots(links: List<SupersedeLink>): List<String> {
        val news = links.map { it.newHash.lowercase() }.toSet()
        return links.map { it.oldHash.lowercase() }.filter { it !in news }.distinct()
    }

    /**
     * Resolution (§7): root → winning hash, for every chain in
     * which any hash has produced a receipt (is in
     * [confirmedHashes]).
     */
    fun resolutions(
        links: List<SupersedeLink>,
        confirmedHashes: Set<String>,
    ): Map<String, String> {
        val confirmed = confirmedHashes.map { it.lowercase() }.toSet()
        return roots(links).mapNotNull { root ->
            val winner = chainHashes(links, root).firstOrNull { it in confirmed }
            winner?.let { root to it }
        }.toMap()
    }

    /**
     * The pruning plan for a resolution pass: every hash of
     * every resolved chain leaves the pending sets (the winner
     * is pruned by the existing rule too — the union is the
     * same set). The link records themselves are retained: they
     * are the only record that the losing attempts ever
     * existed, and the Replaced rows render from them.
     */
    fun prunePlan(
        links: List<SupersedeLink>,
        confirmedHashes: Set<String>,
    ): Set<String> =
        resolutions(links, confirmedHashes).keys
            .flatMap { chainHashes(links, it) }
            .toSet()

    /** One losing attempt's Activity row (§6/§7). */
    data class ReplacedRow(
        val rootHash: String,
        val loserHash: String,
        /** Null while the race is still open. */
        val winnerHash: String?,
    )

    /**
     * The Replaced rows for one chain's links: once a winner is
     * known, every other attempt in its chain is a loser; while
     * the race is open, every superseded attempt (all but the
     * live one, which has its own pending row) is a loser with
     * no winner yet.
     */
    fun replacedRows(
        links: List<SupersedeLink>,
        confirmedHashes: Set<String>,
    ): List<ReplacedRow> {
        val resolved = resolutions(links, confirmedHashes)
        return roots(links).flatMap { root ->
            val chain = chainHashes(links, root)
            val winner = resolved[root]
            val losers = if (winner != null) {
                chain.filter { !it.equals(winner, ignoreCase = true) }
            } else {
                chain.dropLast(1)
            }
            losers.map { ReplacedRow(root, it, winner) }
        }
    }
}
