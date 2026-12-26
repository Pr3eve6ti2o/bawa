package com.bawa.wallet.dapp

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.send.SimulationChanges
import com.bawa.wallet.send.Signer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.math.BigInteger

/**
 * CONNECT3H: message-signing digests and the risk decoding
 * the approval sheets render. Signing itself always goes
 * through the wallet's existing [Signer] funnel
 * (WalletViewModel.currentSigner: watch refusal + device
 * trust + vault-unlocked seed) — this file only prepares the
 * exact 32-byte hash and normalises the signature's v.
 */
object DappSigning {

    /** EIP-191 personal_sign digest. */
    fun personalSignDigest(message: ByteArray): ByteArray {
        val prefix = "\u0019Ethereum Signed Message:\n${message.size}"
            .toByteArray(Charsets.UTF_8)
        return Eip712.keccak(prefix + message)
    }

    /**
     * Signs [hash] and returns 0x r||s||v with v in {27,28}
     * (the form personal_sign / typed-data verifiers expect;
     * WalletCore may return yParity 0/1).
     */
    fun signHashHex(signer: Signer, hash: ByteArray): String {
        require(hash.size == 32) { "hash must be 32 bytes" }
        val signature = signer.signHash(hash)
        require(signature.size == 65) { "signature must be 65 bytes" }
        val out = signature.copyOf()
        val v = out[64].toInt() and 0xff
        out[64] = when (v) {
            0, 1 -> (v + 27).toByte()
            27, 28 -> v.toByte()
            else -> throw IllegalStateException("unexpected signature v")
        }
        return Hex.bytesToHex(out)
    }

    /** Human-readable message text when it is printable
     *  UTF-8; null when the sheet must show hex + warning. */
    fun readableMessage(message: ByteArray): String? {
        val text = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(message)).toString()
        }.getOrNull() ?: return null
        if (text.isEmpty()) return ""
        val printable = text.all { ch ->
            !ch.isISOControl() || ch == '\n' || ch == '\r' || ch == '\t'
        }
        return if (printable) text else null
    }
}

/** One named danger the sheet must surface + acknowledge. */
data class DappRisk(val title: String, val detail: String, val requiresAck: Boolean)

object DappRiskPolicy {
    /** Canonical Permit2 verifying contract (same on every EVM chain). */
    const val PERMIT2_CANONICAL = "0x000000000022D473030F116dDEE9F6B43aC78BA3"
    private val UINT256_MAX = BigInteger.ONE.shiftLeft(256) - BigInteger.ONE
    private val UINT160_MAX = BigInteger.ONE.shiftLeft(160) - BigInteger.ONE

    // setApprovalForAll(address,bool)
    private const val SELECTOR_SET_APPROVAL_FOR_ALL = "a22cb465"
    // Permit2 approve(address token,address spender,uint160 amount,uint48 expiration)
    private const val SELECTOR_PERMIT2_APPROVE = "87517c45"

    /**
     * Transaction risks decoded from the exact calldata being
     * signed (reusing SimulationChanges' ERC-20 decode):
     * unlimited ERC-20 allowance, approval-for-all over a
     * collection, Permit2 max allowance, and the generic
     * unknown-contract-call caution.
     */
    fun txRisks(to: String, value: BigInteger, data: ByteArray): List<DappRisk> {
        val risks = mutableListOf<DappRisk>()
        when (val decoded = SimulationChanges.decode(data)) {
            is SimulationChanges.DecodedCall.Approve -> {
                if (decoded.unlimited && decoded.amount.signum() > 0) {
                    risks += DappRisk(
                        "Unlimited token approval",
                        "This lets ${short(decoded.spender)} spend ALL of this " +
                            "token from your account, now and in future, until " +
                            "you revoke it.",
                        requiresAck = true,
                    )
                } else if (decoded.amount.signum() > 0) {
                    risks += DappRisk(
                        "Token approval",
                        "This lets ${short(decoded.spender)} spend up to the " +
                            "approved amount of this token from your account.",
                        requiresAck = false,
                    )
                }
            }
            else -> Unit
        }
        if (data.size >= 68) {
            val selector = Hex.bytesToHex(data.copyOfRange(0, 4))
                .removePrefix("0x").lowercase()
            if (selector == SELECTOR_SET_APPROVAL_FOR_ALL) {
                val operator = addressWord(data, 0)
                val approved = uintWord(data, 1).signum() != 0
                if (approved) {
                    risks += DappRisk(
                        "Approval for all collectibles",
                        "This lets ${short(operator)} transfer ALL collectibles " +
                            "in this collection from your account until you revoke it.",
                        requiresAck = true,
                    )
                }
            }
            if (selector == SELECTOR_PERMIT2_APPROVE && data.size >= 132) {
                val spender = addressWord(data, 1)
                val amount = uintWord(data, 2)
                if (amount == UINT160_MAX) {
                    risks += DappRisk(
                        "Unlimited Permit2 approval",
                        "This lets ${short(spender)} spend ALL of this token " +
                            "through Permit2 until the approval expires or is revoked.",
                        requiresAck = true,
                    )
                }
            }
        }
        if (data.isNotEmpty() && SimulationChanges.decode(data) is SimulationChanges.DecodedCall.Unknown) {
            risks += DappRisk(
                "Contract call",
                "This calls a contract function the wallet cannot decode. " +
                    "Only continue if you trust ${short(to)} and this site.",
                requiresAck = true,
            )
        }
        if (value.signum() > 0 && data.isNotEmpty()) {
            risks += DappRisk(
                "Native coin attached",
                "This contract call also sends native coin from your account.",
                requiresAck = false,
            )
        }
        return risks
    }

    /**
     * Typed-data risks: EIP-2612 Permit and Permit2
     * PermitSingle/PermitBatch grants, especially unlimited
     * amounts. A signature here can move tokens without any
     * further transaction from you — the sheet says so.
     */
    fun typedDataRisks(typed: Eip712.TypedData, connectedChainId: Long? = null): List<DappRisk> {
        val risks = mutableListOf<DappRisk>()
        val message = typed.message
        // Replay shape: no domain chainId means the signature
        // may be valid on other networks too.
        if (Eip712.domainChainId(typed) == null) {
            risks += DappRisk(
                "No network in domain",
                "This typed data does not name a network, so the signature " +
                    "may be replayable on other networks.",
                requiresAck = true,
            )
        }
        // Far-future permit deadlines.
        val deadline = (message["deadline"] as? JsonPrimitive)?.contentOrNull
            ?.let { Eip712.parseInteger(it) }
        if (deadline != null && deadline > java.math.BigInteger.valueOf(
                System.currentTimeMillis() / 1000 + 30L * 24 * 3600,
            )
        ) {
            risks += DappRisk(
                "Long-lived permit",
                "This permit stays valid for more than 30 days.",
                requiresAck = false,
            )
        }
        fun text(obj: JsonObject, name: String): String? =
            (obj[name] as? JsonPrimitive)?.contentOrNull
        fun amount(obj: JsonObject, name: String): BigInteger? =
            text(obj, name)?.let { Eip712.parseInteger(it) }

        // B19 wave 2: the verifying contract is part of the
        // grant. Permit2 grants must name the canonical
        // Permit2 contract; a lookalike verifying contract
        // is a different (unreviewed) spender surface. A
        // Permit with no verifying contract names no token
        // contract at all.
        val verifyingContract =
            (typed.domain["verifyingContract"] as? JsonPrimitive)
                ?.contentOrNull
        if (typed.primaryType == "PermitSingle" ||
            typed.primaryType == "PermitBatch"
        ) {
            if (!verifyingContract.equals(PERMIT2_CANONICAL, ignoreCase = true)) {
                risks += DappRisk(
                    "Not the canonical Permit2 contract",
                    "This Permit2 grant names " +
                        (verifyingContract?.let { short(it) } ?: "no contract") +
                        " instead of the canonical Permit2 contract. " +
                        "Only sign if you trust that contract with " +
                        "the listed token(s).",
                    requiresAck = true,
                )
            }
        } else if (typed.primaryType == "Permit" &&
            verifyingContract.isNullOrBlank()
        ) {
            risks += DappRisk(
                "No verifying contract",
                "This permit does not name the token contract " +
                    "that would honour it.",
                requiresAck = true,
            )
        }
        // B19 wave 2: Permit2 detail expirations and the
        // signature deadline are long-lived-grant shapes the
        // deadline check above does not see.
        val farFuture = java.math.BigInteger.valueOf(
            System.currentTimeMillis() / 1000 + 30L * 24 * 3600,
        )
        val sigDeadline = amount(message, "sigDeadline")
        if (sigDeadline != null && sigDeadline > farFuture) {
            risks += DappRisk(
                "Long-lived permit signature",
                "This permit signature stays usable for more than 30 days.",
                requiresAck = true,
            )
        }

        when (typed.primaryType) {
            "Permit" -> {
                val spender = text(message, "spender") ?: "the spender"
                val value = amount(message, "value")
                if (value == UINT256_MAX) {
                    risks += DappRisk(
                        "Unlimited token permit",
                        "Signing lets ${short(spender)} spend ALL of this token " +
                            "from your account. No further transaction from you " +
                            "is needed.",
                        requiresAck = true,
                    )
                } else {
                    risks += DappRisk(
                        "Token permit",
                        "Signing lets ${short(spender)} spend tokens from your " +
                            "account up to the permitted amount, with no further " +
                            "transaction from you.",
                        requiresAck = true,
                    )
                }
            }
            "PermitSingle", "PermitBatch" -> {
                val spender = text(message, "spender") ?: "the spender"
                val details = when (typed.primaryType) {
                    "PermitSingle" -> listOfNotNull(message["details"] as? JsonObject)
                    else -> (message["details"] as? JsonArray)
                        ?.mapNotNull { it as? JsonObject } ?: emptyList()
                }
                val unlimited = details.any { amount(it, "amount") == UINT160_MAX }
                if (details.any {
                        val expiration = amount(it, "expiration")
                        expiration != null && expiration > farFuture
                    }
                ) {
                    risks += DappRisk(
                        "Long-lived Permit2 grant",
                        "This grant stays valid for more than 30 days.",
                        requiresAck = true,
                    )
                }
                risks += DappRisk(
                    if (unlimited) "Unlimited Permit2 grant" else "Permit2 grant",
                    "Signing lets ${short(spender)} spend " +
                        (if (unlimited) "ALL of the listed token(s) " else "the listed token amount(s) ") +
                        "from your account through Permit2, with no further " +
                        "transaction from you.",
                    requiresAck = true,
                )
            }
            else -> {
                // Generic caution: any typed signature can be an
                // off-chain authorisation.
                risks += DappRisk(
                    "Off-chain signature",
                    "This signature can authorise actions off-chain. Only sign " +
                        "if you understand what this site will do with it.",
                    requiresAck = false,
                )
            }
        }
        return risks
    }

    /** Flattened readable field lines for the typed-data sheet
     *  (bounded; values truncated, never hidden entirely). */
    fun typedDataLines(typed: Eip712.TypedData, maxLines: Int = 24): List<Pair<String, String>> {
        val lines = mutableListOf<Pair<String, String>>()
        var truncated = false
        fun walk(prefix: String, element: kotlinx.serialization.json.JsonElement, depth: Int) {
            if (lines.size >= maxLines) {
                truncated = true
                return
            }
            if (depth > 4) {
                // B19: depth truncation is shown, never silent.
                lines += prefix to "(nested value — not shown in full)"
                return
            }
            when (element) {
                is JsonObject -> for ((key, value) in element) {
                    walk(if (prefix.isEmpty()) key else "$prefix.$key", value, depth + 1)
                }
                is JsonArray -> element.forEachIndexed { index, value ->
                    walk("$prefix[$index]", value, depth + 1)
                }
                is JsonPrimitive -> {
                    val text = element.contentOrNull.orEmpty()
                    lines += prefix to if (text.length > 120) {
                        // B19: value truncation is marked with
                        // the full length, never silent.
                        text.take(120) + "… (" + text.length + " characters in full)"
                    } else {
                        text
                    }
                }
                else -> lines += prefix to "—"
            }
        }
        walk("", typed.message, 0)
        if (truncated) {
            lines += "…" to "More fields exist than are shown here. " +
                "Only sign if you understand the full request."
        }
        return lines
    }

    private fun addressWord(data: ByteArray, index: Int): String {
        val start = 4 + index * 32 + 12
        return Hex.bytesToHex(data.copyOfRange(start, start + 20))
    }

    private fun uintWord(data: ByteArray, index: Int): BigInteger {
        val start = 4 + index * 32
        return BigInteger(1, data.copyOfRange(start, start + 32))
    }

    /**
     * B18 (EIP-7702): risk for an account whose code is a
     * delegation designator (0xef0100 + delegate), or null
     * for ordinary code. Callers read eth_getCode for the
     * sender/recipient and surface this before signing.
     */
    fun delegationRisk(codeHex: String?): DappRisk? {
        if (codeHex == null) return null
        val code = codeHex.removePrefix("0x").lowercase()
        if (code.length != 46 || !code.startsWith("ef0100")) return null
        val delegate = "0x" + code.substring(6)
        return DappRisk(
            "Delegated account (EIP-7702)",
            "This account delegates to contract code at " +
                short(delegate) + ". Signatures for it carry " +
                "delegate-code risk.",
            requiresAck = true,
        )
    }

    fun short(address: String): String =
        if (address.length > 18) "${address.take(10)}…${address.takeLast(8)}" else address
}

/**
 * EIP-4361 Sign-In with Ethereum validation (audit C20): a
 * SIWE-shaped message must name THIS origin's host, THIS
 * account and THIS chain, and must not be expired. A
 * mismatch is blocked, never merely warned — a login
 * signature for another site is the phishing payload itself.
 */
object SiwePolicy {
    data class Parsed(
        val domain: String,
        val address: String,
        val chainId: Long?,
        val expirationTime: String?,
    )

    private val HEADER = Regex(
        "^([^\\s]+) wants you to sign in with your Ethereum account:\\s*$",
    )

    /** Null when the text is not SIWE-shaped at all. */
    fun parse(text: String): Parsed? {
        val lines = text.lines()
        if (lines.size < 2) return null
        val match = HEADER.matchEntire(lines[0].trim()) ?: return null
        val domain = match.groupValues[1]
        val address = lines[1].trim()
        var chainId: Long? = null
        var expiration: String? = null
        for (line in lines.drop(2)) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("Chain ID:") ->
                    chainId = trimmed.removePrefix("Chain ID:").trim().toLongOrNull()
                trimmed.startsWith("Expiration Time:") ->
                    expiration = trimmed.removePrefix("Expiration Time:").trim()
            }
        }
        return Parsed(domain, address, chainId, expiration)
    }

    /**
     * Returns a plain block reason, or null when the SIWE
     * message matches origin/account/chain and is unexpired.
     * [nowEpochSeconds] is injected for tests.
     */
    fun blockReason(
        parsed: Parsed,
        originHost: String,
        account: String,
        chainId: Long,
        nowEpochSeconds: Long,
    ): String? {
        val domainHost = parsed.domain.substringBefore(':').lowercase()
        if (domainHost != originHost.lowercase()) {
            return "This sign-in message names ${parsed.domain}, not $originHost. " +
                "It was blocked."
        }
        if (!parsed.address.equals(account, ignoreCase = true)) {
            return "This sign-in message names a different account. It was blocked."
        }
        if (parsed.chainId != null && parsed.chainId != chainId) {
            return "This sign-in message names a different network. It was blocked."
        }
        val expiry = parsed.expirationTime?.let { parseIsoEpoch(it) }
        if (parsed.expirationTime != null && expiry == null) {
            return "This sign-in message has an unreadable expiry. It was blocked."
        }
        if (expiry != null && expiry < nowEpochSeconds) {
            return "This sign-in message has expired. It was blocked."
        }
        return null
    }

    private fun parseIsoEpoch(text: String): Long? = runCatching {
        java.time.Instant.parse(text).epochSecond
    }.getOrNull() ?: runCatching {
        java.time.OffsetDateTime.parse(text).toEpochSecond()
    }.getOrNull()
}
