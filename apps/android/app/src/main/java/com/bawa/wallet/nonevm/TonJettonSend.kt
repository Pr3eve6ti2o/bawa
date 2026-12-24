package com.bawa.wallet.nonevm

import com.google.protobuf.ByteString
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import java.math.BigInteger
import java.util.Base64
import wallet.core.java.AnySigner
import wallet.core.jni.CoinType

/**
 * PB-R2: the TON Jetton send path (signing half) plus a
 * wallet-version-aware native signer. Broadcast stays
 * TonService.broadcast — a Jetton transfer is the same
 * signed external message carrying one internal message to
 * the sender's own Jetton wallet with a TEP-74 transfer
 * body, which WalletCore builds from its JettonTransfer
 * proto (present in 4.8.4: queryId, jettonAmount, toOwner,
 * responseAddress, forwardAmount, customPayload — javap
 * evidence, 11 Dec 2026). No hand-rolled transfer cell.
 *
 * Safety shape, unchanged from the native path: the caller
 * (ViewModel, behind its existing step-up gate) prepares
 * and reviews; this signer only signs what it is given,
 * validates every field, and then PROVES the signed BoC
 * with TonStateInitVerifier (destination = our address for
 * [version], state-init exactly at seqno 0, code/data
 * hashes exact) before returning it. Nothing here weakens
 * a gate, embeds a key, or talks to a backend.
 *
 * Attached TON: a Jetton transfer internal message must
 * carry TON for gas; the unspent remainder is refunded to
 * the response address (our own wallet). The default
 * attachment is [JETTON_ATTACHED_NANO] (0.05 TON, the
 * common wallet figure) with a 1-nano forward amount so
 * the recipient's Jetton wallet emits its transfer
 * notification. Both are explicit parameters the review
 * screen must show as "attached, excess refunded", never
 * as a fee.
 */
object TonWalletSigner {

    /** Default TON attached to a Jetton transfer (0.05 TON, excess refunded). */
    const val JETTON_ATTACHED_NANO: Long = 50_000_000L

    /** Forward amount that triggers the recipient notification (1 nano). */
    const val JETTON_FORWARD_NANO: Long = 1L

    /** A signed TON external message, proven by TonStateInitVerifier. */
    data class Plan(
        val signedBocBase64: String,
        val txHash: String,
        val fromAddress: String,
        val version: TonWalletVersion,
        val sequenceNumber: Long,
        /** True when the message deploys the wallet (seqno 0). */
        val deploysWallet: Boolean,
    )

    /**
     * Signs a native TON transfer from the [version] wallet.
     * Same fields and mode as NonEvmSigner.signTonTransfer
     * (which stays the V4R2 path the shipped UI calls);
     * this adds the version choice and the BoC proof.
     */
    fun signNativeTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        version: TonWalletVersion,
        toAddress: String,
        amountNano: BigInteger,
        sequenceNumber: Long,
        expireAt: Long,
    ): Plan {
        require(TonAddress.isValid(toAddress)) { "invalid TON recipient" }
        require(amountNano.signum() > 0) { "TON amount must be positive" }
        val transfer = wallet.core.jni.proto.TheOpenNetwork.Transfer.newBuilder()
            .setDest(toAddress)
            .setAmount(ByteString.copyFrom(minimalBigEndian(amountNano)))
            .setMode(TonChains.SEND_MODE)
            .setBounceable(TonAddress.isBounceable(toAddress))
            .build()
        return sign(mnemonic, accountIndex, version, transfer, sequenceNumber, expireAt)
    }

    /**
     * Signs a Jetton transfer. [jettonWalletAddress] is the
     * SENDER's Jetton wallet for the master (from
     * JettonBalance.walletAddress — never the master, never
     * the recipient's wallet); [toOwner] is the recipient
     * owner address; [amountRaw] is in the Jetton's smallest
     * unit. The response address is our own wallet, so the
     * excess attached TON refunds to us.
     */
    fun signJettonTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        version: TonWalletVersion,
        jettonWalletAddress: String,
        toOwner: String,
        amountRaw: BigInteger,
        sequenceNumber: Long,
        expireAt: Long,
        attachedNano: Long = JETTON_ATTACHED_NANO,
        forwardNano: Long = JETTON_FORWARD_NANO,
        queryId: Long = 0L,
    ): Plan {
        require(TonAddress.isValid(jettonWalletAddress)) {
            "invalid Jetton wallet address"
        }
        require(TonAddress.isValid(toOwner)) { "invalid Jetton recipient" }
        require(amountRaw.signum() > 0) { "Jetton amount must be positive" }
        require(attachedNano > forwardNano && forwardNano >= 0) {
            "attached TON must exceed the forward amount"
        }
        val pub = KeyEngine.tonPublicKeyBytes(mnemonic, accountIndex)
        val ownAddress = TonWalletDerivation.encode(version, pub)
        val jetton = wallet.core.jni.proto.TheOpenNetwork.JettonTransfer.newBuilder()
            .setQueryId(queryId)
            .setJettonAmount(ByteString.copyFrom(minimalBigEndian(amountRaw)))
            .setToOwner(toOwner)
            .setResponseAddress(ownAddress)
            .setForwardAmount(
                ByteString.copyFrom(minimalBigEndian(BigInteger.valueOf(forwardNano))),
            )
            .build()
        // The internal message goes to our Jetton wallet,
        // bounceable (a failed Jetton transfer must bounce
        // the attached TON back, not strand it), carrying
        // the attached TON; mode 3 as the native path.
        val transfer = wallet.core.jni.proto.TheOpenNetwork.Transfer.newBuilder()
            .setDest(jettonWalletAddress)
            .setAmount(ByteString.copyFrom(minimalBigEndian(BigInteger.valueOf(attachedNano))))
            .setMode(TonChains.SEND_MODE)
            .setBounceable(true)
            .setJettonTransfer(jetton)
            .build()
        return sign(mnemonic, accountIndex, version, transfer, sequenceNumber, expireAt)
    }

    /**
     * Signs one internal message with a locally built body
     * cell (STON.fi swap). WalletCore Transfer.customPayload
     * is the raw one-cell BoC internal body — distinct from
     * JettonTransfer.customPayload (the TEP-74 maybe-ref),
     * which must never carry a forward payload. The caller
     * decode-back verifies the signed message (TonStonSwap)
     * before broadcast; this signer proves the external
     * envelope exactly as the other paths.
     */
    fun signCustomBody(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        version: TonWalletVersion,
        destAddress: String,
        amountNano: BigInteger,
        bodyBocBase64: String,
        sequenceNumber: Long,
        expireAt: Long,
    ): Plan {
        require(TonAddress.isValid(destAddress)) {
            "invalid TON destination"
        }
        require(amountNano.signum() > 0) { "TON amount must be positive" }
        // Body must parse as exactly one ordinary cell tree.
        TonBoc.parseRoot(bodyBocBase64)
        val transfer = wallet.core.jni.proto.TheOpenNetwork.Transfer.newBuilder()
            .setDest(destAddress)
            .setAmount(ByteString.copyFrom(minimalBigEndian(amountNano)))
            .setMode(TonChains.SEND_MODE)
            .setBounceable(true)
            .setCustomPayload(bodyBocBase64)
            .build()
        return sign(mnemonic, accountIndex, version, transfer, sequenceNumber, expireAt)
    }

    private fun sign(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        version: TonWalletVersion,
        transfer: wallet.core.jni.proto.TheOpenNetwork.Transfer,
        sequenceNumber: Long,
        expireAt: Long,
    ): Plan {
        require(sequenceNumber in 0..Int.MAX_VALUE.toLong()) { "TON seqno out of range" }
        require(expireAt in 1..Int.MAX_VALUE.toLong()) { "TON expiry out of range" }
        val priv = KeyEngine.tonPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.tonPublicKeyBytes(mnemonic, accountIndex)
        try {
            val input = wallet.core.jni.proto.TheOpenNetwork.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setPublicKey(ByteString.copyFrom(pub))
                .setSequenceNumber(sequenceNumber.toInt())
                .setExpireAt(expireAt.toInt())
                .setWalletVersion(
                    when (version) {
                        TonWalletVersion.V4R2 ->
                            wallet.core.jni.proto.TheOpenNetwork.WalletVersion.WALLET_V4_R2
                        TonWalletVersion.V5R1 ->
                            wallet.core.jni.proto.TheOpenNetwork.WalletVersion.WALLET_V5_R1
                    },
                )
                .addMessages(transfer)
                .build()
            val output = AnySigner.sign(
                input, CoinType.TON,
                wallet.core.jni.proto.TheOpenNetwork.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "TON signing failed: ${output.errorMessage}"
            }
            val bocBase64 = output.encoded
            check(bocBase64.isNotEmpty()) { "TON signing produced an empty message" }
            // Prove the signed message before it can be
            // broadcast: our destination, state-init exactly
            // at seqno 0, exact code/data hashes. This is
            // the full OP-TON-STATEINIT check, run on every
            // message this signer returns.
            val proven = TonStateInitVerifier.verifyForWallet(
                bocBase64 = bocBase64,
                version = version,
                pubkey32 = pub,
                sequenceNumber = sequenceNumber,
            )
            // The signer's message hash must be the parsed
            // root cell's hash — the hash broadcast reports.
            val rootHash = TonBoc.parseRoot(bocBase64).hash()
            val txHash = TonAddress.hexOf(output.hash.toByteArray())
            check(txHash.length == 64) { "TON message hash is not 32 bytes" }
            check(txHash == TonAddress.hexOf(rootHash)) {
                "TON signer hash does not match the signed message cell"
            }
            return Plan(
                signedBocBase64 = bocBase64,
                txHash = txHash,
                fromAddress = TonWalletDerivation.encode(version, pub),
                version = version,
                sequenceNumber = sequenceNumber,
                deploysWallet = proven.hasStateInit,
            )
        } finally {
            priv.fill(0)
        }
    }

    private fun minimalBigEndian(amount: BigInteger): ByteArray {
        require(amount.signum() >= 0) { "amount must be non-negative" }
        if (amount.signum() == 0) return byteArrayOf(0)
        val bytes = amount.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) {
            bytes.copyOfRange(1, bytes.size)
        } else {
            bytes
        }
    }
}

/**
 * The decision-free prepare checks for a Jetton send, as a
 * pure function the ViewModel review can call: returns a
 * plain refusal reason, or null when the send may proceed
 * to signing. Balance figures are the caller's live reads;
 * an unknown balance must be passed as null and refuses —
 * never treated as zero or as sufficient.
 */
object TonJettonSendPolicy {

    fun refusal(
        jetton: JettonBalance,
        amountRaw: BigInteger,
        tonBalanceNano: BigInteger?,
        attachedNano: Long = TonWalletSigner.JETTON_ATTACHED_NANO,
        feeReserveNano: Long = TonChains.TON_FEE_FALLBACK_NANO,
    ): String? {
        if (amountRaw.signum() <= 0) return "Enter an amount."
        if (jetton.walletAddress.isBlank() || !TonAddress.isValid(jetton.walletAddress)) {
            return "This Jetton wallet couldn't be verified. Refresh and try again."
        }
        if (amountRaw > jetton.balanceRaw) {
            return "Amount exceeds your ${jetton.symbol} balance."
        }
        if (tonBalanceNano == null) return "TON balance unknown. Refresh and try again."
        val needed = BigInteger.valueOf(attachedNano + feeReserveNano)
        if (tonBalanceNano < needed) {
            return "Not enough TON for the Jetton transfer fee."
        }
        return null
    }

    /** Base64 sanity for a signed BoC about to be broadcast (magic + decodable). */
    fun isBroadcastableBoc(bocBase64: String): Boolean = runCatching {
        val raw = Base64.getDecoder().decode(bocBase64.trim())
        raw.size >= 4 && raw[0] == 0xb5.toByte() && raw[1] == 0xee.toByte() &&
            raw[2] == 0x9c.toByte() && raw[3] == 0x72.toByte()
    }.getOrDefault(false)
}
