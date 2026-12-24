package com.bawa.wallet.nonevm

import com.google.protobuf.ByteString
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import java.math.BigInteger
import java.util.Base64
import org.bouncycastle.math.ec.rfc8032.Ed25519
import wallet.core.jni.CoinType
import wallet.core.jni.MessageSigner

/**
 * PB-R4 / OP-SUI-SIP58.
 *
 * Two distinct legs hide under this ID, kept separate here:
 *
 * 1. Personal-message signing (the leg this batch was
 *    asked for): WalletCore 4.8.4 carries
 *    Sui.MessageSigningInput/Output (privateKey + message
 *    → signature; javap on wallet-core-proto-4.8.4.jar,
 *    11 Dec 2026), reached through MessageSigner.sign.
 *    The returned signature is never trusted on shape
 *    alone: it must decode to the 97-byte Sui serialized
 *    form (0x00 flag ‖ 64-byte ed25519 ‖ our public key)
 *    AND verify locally against the Sui personal-message
 *    digest — Blake2b-256(intent [3,0,0] ‖ BCS
 *    vector<u8> message) — before it is returned. A
 *    signature that cannot be proven is an error, not a
 *    result. Signing is a gated action: the caller must
 *    show the exact message in a review sheet behind the
 *    existing step-up gate (integration hook, not built
 *    here — shared UI is out of this batch's scope).
 *
 * 2. SIP-58 address-balance SPENDING (the original open
 *    leg): still not safely buildable on WalletCore
 *    4.8.4. Its Sui.SigningInput ends at gasBudget /
 *    referenceGasPrice — there is no valid_during /
 *    expiration field and no FundsWithdrawal input
 *    (full builder surface inspected by javap, same date),
 *    so a transaction paying gas from the address balance
 *    (empty gas payment + ValidDuring expiration, per
 *    docs.sui.io address-balances) cannot be expressed.
 *    Hand-rolling the BCS ProgrammableTransaction and
 *    signing it ourselves would be unprovable offline
 *    (no funded address-balance account to arbitrate
 *    against), so it is NOT shipped. What is shipped:
 *    the honest detection/refusal policy below, so an
 *    address-balance-only account gets a plain reason
 *    instead of a doomed signature, plus the ValidDuring
 *    window rules a future WalletCore must satisfy.
 */
object SuiMessageSigner {

    /** Largest personal message this signer will sign (64 KiB). */
    const val MAX_MESSAGE_BYTES: Int = 65_536

    data class SignedMessage(
        /** Base64 serialized signature: 0x00 ‖ sig(64) ‖ pubkey(32). */
        val signatureBase64: String,
        val address: String,
        /** Hex Blake2b-256 personal-message digest that was signed. */
        val digestHex: String,
    )

    /**
     * The Sui personal-message digest: Blake2b-256 over
     * intent bytes [PersonalMessage=3, version=0, app=0]
     * and the BCS encoding of the message as vector<u8>
     * (ULEB128 length ‖ bytes).
     */
    fun personalMessageDigest(message: ByteArray): ByteArray {
        val bcs = uleb128(message.size) + message
        return SuiAddress.blake2b256(byteArrayOf(3, 0, 0) + bcs)
    }

    fun uleb128(value: Int): ByteArray {
        require(value >= 0) { "ULEB128 of negative value" }
        val out = mutableListOf<Byte>()
        var remaining = value
        do {
            var byte = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) byte = byte or 0x80
            out += byte.toByte()
        } while (remaining != 0)
        return out.toByteArray()
    }

    /** Local ed25519 verification of a serialized Sui signature over [message]. */
    fun verify(message: ByteArray, signatureBase64: String, pubkey32: ByteArray): Boolean {
        if (pubkey32.size != 32) return false
        val raw = runCatching { Base64.getDecoder().decode(signatureBase64.trim()) }
            .getOrNull() ?: return false
        if (raw.size != 97 || raw[0] != 0.toByte()) return false
        if (!raw.copyOfRange(65, 97).contentEquals(pubkey32)) return false
        val digest = personalMessageDigest(message)
        return Ed25519.verify(raw, 1, pubkey32, 0, digest, 0, digest.size)
    }

    /**
     * Signs [message] as a Sui personal message for the
     * account. Throws on an empty/oversized message, a
     * WalletCore error, or a signature that fails the
     * local proof above.
     */
    fun sign(mnemonic: SeedMaterial, accountIndex: Int, message: ByteArray): SignedMessage {
        require(message.isNotEmpty()) { "Sui message is empty" }
        require(message.size <= MAX_MESSAGE_BYTES) {
            "Sui message exceeds $MAX_MESSAGE_BYTES bytes"
        }
        val priv = KeyEngine.suiPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.suiPublicKeyBytes(mnemonic, accountIndex)
        try {
            val input = wallet.core.jni.proto.Sui.MessageSigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setMessageBytes(ByteString.copyFrom(message))
                .build()
            val outputBytes = MessageSigner.sign(CoinType.SUI, input.toByteArray())
                ?: throw IllegalStateException("Sui message signing produced no output")
            val output = wallet.core.jni.proto.Sui.MessageSigningOutput
                .parseFrom(outputBytes)
            check(output.errorMessage.isNullOrEmpty()) {
                "Sui message signing failed: ${output.errorMessage}"
            }
            val signature = output.signature
            check(signature.isNotEmpty()) { "Sui message signing produced no signature" }
            check(verify(message, signature, pub)) {
                "Sui message signature failed local verification"
            }
            return SignedMessage(
                signatureBase64 = signature,
                address = SuiAddress.encode(pub),
                digestHex = SuiAddress.hexOf(personalMessageDigest(message)),
            )
        } finally {
            priv.fill(0)
        }
    }
}

/**
 * SIP-58 address-balance policy: detection, the honest
 * refusal, and the ValidDuring window a future signer
 * must produce. Pure functions; no signing happens here.
 */
object SuiAddressBalancePolicy {

    /**
     * Whether WalletCore 4.8.4 can spend from the address
     * balance. False — see the file header for the proto
     * evidence. Flip only with a WalletCore whose
     * Sui.SigningInput carries an expiration/valid_during
     * field, proven by javap + a device signing test.
     */
    const val WALLET_CORE_SUPPORTS_VALID_DURING: Boolean = false

    /**
     * Plain refusal when a send cannot be funded from Coin
     * objects, or null when coin-object funding suffices.
     * [totalBalanceMist] is the GraphQL balance (coin
     * objects + address balance); [coinObjectTotalMist] is
     * the sum over spendable Coin objects the caller read.
     * Unknown figures (null) refuse as unknown, never as
     * zero.
     */
    fun refusal(
        amountMist: BigInteger,
        gasBudgetMist: Long,
        totalBalanceMist: BigInteger?,
        coinObjectTotalMist: BigInteger?,
        coinObjectCount: Int,
    ): String? {
        if (amountMist.signum() <= 0) return "Enter an amount."
        if (totalBalanceMist == null || coinObjectTotalMist == null) {
            return "SUI balance unknown. Refresh and try again."
        }
        val needed = amountMist + BigInteger.valueOf(gasBudgetMist)
        if (totalBalanceMist < needed) return "Insufficient SUI balance."
        if (coinObjectCount == 0 || coinObjectTotalMist < needed) {
            // Funds exist but sit in the SIP-58 address
            // balance, which this signer cannot spend yet.
            return "This SUI is in your address balance, which " +
                "sending doesn't support yet. Receive SUI to a " +
                "coin object first."
        }
        return null
    }

    /** The address-balance portion implied by two live reads (never negative). */
    fun addressBalanceMist(
        totalBalanceMist: BigInteger,
        coinObjectTotalMist: BigInteger,
    ): BigInteger = (totalBalanceMist - coinObjectTotalMist)
        .coerceAtLeast(BigInteger.ZERO)

    /**
     * A ValidDuring expiration window per SIP-58 gas rules:
     * both epoch bounds set, max at most min + 1, a chain
     * identifier, and a nonce that MUST be unique per
     * transaction inside the window (a persisted counter,
     * never a constant — identical windows + nonce are a
     * duplicate digest). Validated here so the future
     * WalletCore integration cannot construct an illegal
     * window.
     */
    data class ValidDuring(
        val minEpoch: Long,
        val maxEpoch: Long,
        val chainIdentifierBase58: String,
        val nonce: Long,
    ) {
        init {
            require(minEpoch >= 0) { "ValidDuring minEpoch negative" }
            require(maxEpoch == minEpoch || maxEpoch == minEpoch + 1) {
                "ValidDuring maxEpoch must be minEpoch or minEpoch + 1"
            }
            require(chainIdentifierBase58.isNotBlank()) {
                "ValidDuring chain identifier missing"
            }
            require(nonce in 0..0xFFFF_FFFFL) { "ValidDuring nonce not u32" }
        }
    }

    fun validDuring(
        currentEpoch: Long,
        chainIdentifierBase58: String,
        nonce: Long,
    ): ValidDuring = ValidDuring(
        minEpoch = currentEpoch,
        maxEpoch = currentEpoch + 1,
        chainIdentifierBase58 = chainIdentifierBase58,
        nonce = nonce,
    )
}
