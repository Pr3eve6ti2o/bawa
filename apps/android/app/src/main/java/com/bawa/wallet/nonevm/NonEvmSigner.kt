package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.SeedMaterial

import com.google.protobuf.ByteString
import com.bawa.wallet.engine.KeyEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import wallet.core.java.AnySigner
import wallet.core.jni.BitcoinScript
import wallet.core.jni.CoinType
import wallet.core.jni.proto.Bitcoin
import wallet.core.jni.proto.Common
import wallet.core.jni.proto.Cosmos
import wallet.core.jni.proto.Solana

/**
 * WalletCore signing for Solana and Bitcoin (B24). Pure construction
 * + signing; broadcasting lives in NonEvmService.
 */
object NonEvmSigner {

    /** A signed Solana transfer, base64-encoded for sendTransaction. */
    fun signSolTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        recipient: String,
        lamports: Long,
        recentBlockhash: String,
    ): String {
        val key = KeyEngine.solPrivateKeyBytes(mnemonic, accountIndex)
        try {
            val input = Solana.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(key))
                .setRecentBlockhash(recentBlockhash)
                .setTransferTransaction(
                    Solana.Transfer.newBuilder()
                        .setRecipient(recipient)
                        .setValue(lamports)
                        .build(),
                )
                .build()
            val output = AnySigner.sign(input, CoinType.SOLANA, Solana.SigningOutput.parser())
            check(output.errorMessage.isNullOrEmpty()) {
                "Solana signing failed: ${output.errorMessage}"
            }
            // WalletCore 4.8.4's Solana output is Base58, but the RPC
            // sendTransaction call wants Base64 — always converted,
            // deterministically (AUD-005: the shipped heuristic that
            // guessed the encoding from the string misfired on
            // roughly one output in four; see SolanaEncoding).
            return SolanaEncoding.walletCoreOutputToBase64(output.encoded)
        } finally {
            key.fill(0)
        }
    }

    /**
     * DSGN-224: SOL transfer with a priority fee — the
     * bump/re-send shape (fresh blockhash + ComputeBudget
     * price). Built with the local Solana compiler, not
     * WalletCore, so the priority instructions are explicit.
     * [priority] comes from TxReplacement.solPriorityFee;
     * its maxFeeLamports is what review showed.
     */
    fun signSolTransferWithPriorityFee(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        recipient: String,
        lamports: Long,
        recentBlockhash: String,
        priority: TxReplacement.SolPriority,
    ): String {
        require(lamports > 0) { "lamports must be positive" }
        val seed = KeyEngine.solPrivateKeyBytes(mnemonic, accountIndex)
        try {
            val from = SolanaKeys.publicKey(seed)
            val to = Base58.decode(recipient)
            require(to.size == 32) { "recipient is not a Solana address" }
            val blockhash = Base58.decode(recentBlockhash)
            require(blockhash.size == 32) { "blockhash is not 32 bytes" }
            val computeBudget = Base58.decode("ComputeBudget111111111111111111111111111111")
            val instructions = listOf(
                SolanaInstruction(
                    computeBudget, emptyList(),
                    byteArrayOf(2) + LeWriter.u32(priority.computeUnits),
                ),
                SolanaInstruction(
                    computeBudget, emptyList(),
                    byteArrayOf(3) + LeWriter.u64(priority.microLamportsPerCu),
                ),
                SolanaInstruction(
                    SolanaPrograms.SYSTEM,
                    listOf(
                        AccountMeta(from, isSigner = true, isWritable = true),
                        AccountMeta(to, isSigner = false, isWritable = true),
                    ),
                    LeWriter.u32(2) + LeWriter.u64(lamports),
                ),
            )
            val compiled = SolanaMessageCompiler.compile(from, instructions, blockhash)
            val signed = SolanaMessageCompiler.signTransaction(
                compiled, mapOf(Base58.encode(from) to seed),
            )
            return java.util.Base64.getEncoder().encodeToString(signed)
        } finally {
            seed.fill(0)
        }
    }

    data class BtcPlan(val feeSats: Long, val signedTxHex: String, val txId: String)

    /**
     * Plans and signs a BTC spend with WalletCore: the planner picks
     * UTXOs and computes the fee/change; the review screen shows
     * [BtcPlan.feeSats] before anything is broadcast. Each UTXO's
     * script is the P2WPKH script of OUR OWN address (all UTXOs of
     * the from-address are ours by construction).
     */
    fun planAndSignBtc(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountSats: Long,
        feeRateSatPerVb: Long,
        utxos: List<BtcUtxo>,
    ): BtcPlan = planAndSignUtxo(
        mnemonic = mnemonic,
        accountIndex = accountIndex,
        chain = UtxoChains.BTC,
        fromAddress = fromAddress,
        toAddress = toAddress,
        amountSats = amountSats,
        feeRateSatPerVb = feeRateSatPerVb,
        utxos = utxos,
    )

    /**
     * R7: the generalised UTXO planner — the BTC shape above,
     * parameterised by chain. Differences from BTC, all explicit:
     * - the derivation path and CoinType come from the chain
     *   (the input's coinType is set, so WalletCore picks the
     *   chain's sighash — FORKID for BCH, ZIP-143 for ZEC);
     * - the UTXO script is the P2WPKH script for bech32 chains
     *   (BTC, LTC) and the P2PKH script for legacy chains
     *   (BCH, DOGE, DASH, ZEC) — built from OUR OWN public
     *   key's HASH160 in both cases, exactly as BTC does;
     * - the spendable filter is the same BtcSpendPolicy
     *   boundary (confirmed, plus our own unconfirmed change
     *   where the explorer can prove it — the new chains'
     *   explorers never set isOwnChange, so they spend
     *   confirmed outputs only).
     */
    fun planAndSignUtxo(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        chain: UtxoChain,
        fromAddress: String,
        toAddress: String,
        amountSats: Long,
        feeRateSatPerVb: Long,
        utxos: List<BtcUtxo>,
    ): BtcPlan {
        // B25 decode-before-sign guards (UTXO families incl.
        // LTC/DOGE): refuse shapes a review screen cannot
        // meaningfully show before any key is derived.
        // A037/B15: hard rate ceiling before planning.
        require(amountSats > 0) { "amount must be positive" }
        require(feeRateSatPerVb > 0) { "fee rate must be positive" }
        require(feeRateSatPerVb in 1..2_000) {
            "fee rate above the safety ceiling"
        }
        require(utxos.isNotEmpty()) { "no inputs to spend" }
        require(utxos.all { it.valueSats > 0 && it.vout >= 0 }) {
            "every input needs a positive value and a valid index"
        }
        val priv = KeyEngine.utxoPrivateKeyBytes(mnemonic, accountIndex, chain.coin, chain.pathPrefix)
        val pub = KeyEngine.utxoPublicKeyBytes(mnemonic, accountIndex, chain.coin, chain.pathPrefix)
        try {
            val script = when (chain.addressKind) {
                UtxoAddressKind.P2WPKH_BECH32 -> p2wpkhScript(pub)
                UtxoAddressKind.P2PKH_LEGACY,
                UtxoAddressKind.P2PKH_CASHADDR -> p2pkhScript(pub)
            }
            // JOB5-WAVE2G NE-01: the planning boundary filters
            // to spendable outputs (BtcSpendPolicy) — confirmed
            // outputs plus our own unconfirmed change; an
            // unconfirmed INCOMING output never reaches
            // WalletCore's planner, whatever list the caller
            // handed in.
            val wcUtxos = BtcSpendPolicy.spendable(utxos).map { u ->
                Bitcoin.UnspentTransaction.newBuilder()
                    .setOutPoint(
                        Bitcoin.OutPoint.newBuilder()
                            .setHash(ByteString.copyFrom(hexToBytesReversed(u.txid)))
                            .setIndex(u.vout)
                            .setSequence(TxReplacement.sequenceFor(chain.kind).toInt()) // DSGN-224 BIP-125 signal on BTC/LTC
                            .build(),
                    )
                    .setAmount(u.valueSats)
                    .setScript(ByteString.copyFrom(script))
                    .build()
            }
            val builder = Bitcoin.SigningInput.newBuilder()
                .setCoinType(chain.coin.value())
                .setHashType(BitcoinScript.hashTypeForCoin(chain.coin))
                .setAmount(amountSats)
                .setByteFee(feeRateSatPerVb)
                .setToAddress(toAddress)
                .setChangeAddress(fromAddress)
                .addPrivateKey(ByteString.copyFrom(priv))
                .addAllUtxo(wcUtxos)
            val plan = AnySigner.plan(
                builder.build(), chain.coin, Bitcoin.TransactionPlan.parser(),
            )
            require(plan.fee >= 0) { "planned fee must not be negative" }
            require(
                amountSats + plan.fee <=
                    BtcSpendPolicy.spendable(utxos).sumOf { it.valueSats },
            ) { "amount plus fee exceeds the spendable inputs" }
            check(plan.error == Common.SigningError.OK) {
                "${chain.symbol} planning failed: ${plan.error}"
            }
            // B15 hard fee ceiling: a planned fee above the
            // amount sent (over the dust-scale floor) means
            // the input values cannot be trusted — legacy
            // sighash (DOGE/DASH) does not commit the input
            // amount, so this bound is the last check before
            // signing. Prevout verification against the
            // explorer remains the fuller fix.
            check(
                amountSats <= 100_000 || plan.fee <= amountSats,
            ) { "${chain.symbol} planned fee is above the safety ceiling" }
            val signed = AnySigner.sign(
                builder.setPlan(plan).build(), chain.coin, Bitcoin.SigningOutput.parser(),
            )
            check(signed.errorMessage.isNullOrEmpty()) {
                "${chain.symbol} signing failed: ${signed.errorMessage}"
            }
            return BtcPlan(
                feeSats = plan.fee,
                signedTxHex = bytesToHex(signed.encoded.toByteArray()),
                txId = signed.transactionId,
            )
        } finally {
            priv.fill(0)
        }
    }

    /** OP_0 PUSH20 HASH160(compressed pubkey) — the BIP-84 script. */
    fun p2wpkhScript(uncompressedPubKey65: ByteArray): ByteArray =
        byteArrayOf(0x00, 0x14) + KeyEngine.hash160OfUncompressed(uncompressedPubKey65)

    /**
     * OP_DUP OP_HASH160 PUSH20 HASH160(compressed pubkey)
     * OP_EQUALVERIFY OP_CHECKSIG — the legacy P2PKH script for
     * BCH / DOGE / DASH / ZEC. The HASH160 is of the compressed
     * key, exactly as the address encodings use it.
     */
    fun p2pkhScript(uncompressedPubKey65: ByteArray): ByteArray {
        val hash160 = KeyEngine.hash160OfUncompressed(uncompressedPubKey65)
        return byteArrayOf(
            0x76.toByte(), 0xa9.toByte(), 0x14.toByte(),
        ) + hash160 + byteArrayOf(0x88.toByte(), 0xac.toByte())
    }

    private fun hexToBytesReversed(hex: String): ByteArray {
        val bytes = ByteArray(hex.length / 2) {
            hex.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
        return bytes.reversedArray()
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    // ---------- Cosmos (R1, UPSTREAM-DATA Batch 4a) ----------

    /**
     * A signed Cosmos MsgSend, ready for the LCD broadcast
     * endpoint. [txHash] is the SHA-256 of the serialised
     * TxRaw bytes (uppercase hex, the form the LCD reports);
     * [signatureHex] is the single 64-byte secp256k1
     * signature, carried so the instrumented test can hand
     * it to the independent Python verifier (the signature
     * is checked off-device against the known public key —
     * the test-mnemonic accounts hold no funds, so no live
     * send can complete; see branches/IMPORTEDB4a-cosmos.md).
     */
    data class CosmosPlan(
        val feeBaseUnits: Long,
        val signedTxBase64: String,
        val txHash: String,
        val signatureHex: String,
    )

    /**
     * Signs a Cosmos bank MsgSend with WalletCore
     * (SIGN_MODE_DIRECT over the LCD-read account number +
     * sequence). The message is the standard
     * /cosmos.bank.v1beta1.MsgSend with the chain's native
     * denom; the fee is the chain's pinned fee at the fixed
     * 200,000 gas limit (see CosmosChains). The coin type
     * passed to AnySigner is the chain's own (the
     * path-sibling for Celestia/Mayachain — the key is the
     * same either way, and WalletCore picks the chain's
     * public-key type from it: ethsecp256k1 for Injective,
     * secp256k1 elsewhere).
     */
    fun signCosmosTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        chain: CosmosChain,
        fromAddress: String,
        toAddress: String,
        amountBaseUnits: java.math.BigInteger,
        accountNumber: Long,
        sequence: Long,
    ): CosmosPlan {
        // B25: this signer builds exactly one bank MsgSend.
        // No authz, feegrant or ADR-036 sign-doc shape can be
        // produced here; refuse empty-field variants up front.
        require(amountBaseUnits.signum() > 0) { "amount must be positive" }
        require(chain.chainId.isNotBlank() && chain.denom.isNotBlank()) {
            "chain id and denom must be present"
        }
        require(chain.gasLimit > 0 && chain.feeBaseUnits > 0) {
            "gas limit and fee must be positive"
        }
        require(accountNumber >= 0 && sequence >= 0) {
            "account number and sequence must not be negative"
        }
        val priv = KeyEngine.utxoPrivateKeyBytes(mnemonic, accountIndex, chain.coin, chain.pathPrefix)
        try {
            val send = Cosmos.Message.Send.newBuilder()
                .setFromAddress(fromAddress)
                .setToAddress(toAddress)
                .addAmounts(
                    Cosmos.Amount.newBuilder()
                        .setDenom(chain.denom)
                        .setAmount(amountBaseUnits.toString())
                        .build(),
                )
                .setTypePrefix("/cosmos.bank.v1beta1.MsgSend")
                .build()
            val message = Cosmos.Message.newBuilder()
                .setSendCoinsMessage(send)
                .build()
            val fee = Cosmos.Fee.newBuilder()
                .addAmounts(
                    Cosmos.Amount.newBuilder()
                        .setDenom(chain.denom)
                        .setAmount(chain.feeBaseUnits.toString())
                        .build(),
                )
                .setGas(chain.gasLimit)
                .build()
            val input = Cosmos.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setChainId(chain.chainId)
                .setAccountNumber(accountNumber)
                .setSequence(sequence)
                .setFee(fee)
                .addMessages(message)
                .setMemo("")
                .setSigningMode(Cosmos.SigningMode.Protobuf)
                // The broadcast mode the app posts with
                // (BROADCAST_MODE_SYNC) — the envelope below
                // then agrees with the POST the service sends.
                .setMode(Cosmos.BroadcastMode.SYNC)
                .build()
            val output = AnySigner.sign(input, chain.coin, Cosmos.SigningOutput.parser())
            check(output.errorMessage.isNullOrEmpty()) {
                "${chain.symbol} signing failed: ${output.errorMessage}"
            }
            // WalletCore 4.8.4's Cosmos signer returns its
            // "serialized" output as a JSON broadcast
            // envelope, NOT the raw TxRaw:
            // {"mode":"BROADCAST_MODE_SYNC",
            //  "tx_bytes":"<base64 TxRaw>"}
            // The node decodes tx_bytes as a TxRaw, so the
            // JSON string itself is not a transaction — the
            // inner bytes are. (Caught 9 Dec 2026: the first
            // Batch 4a build posted the JSON string as
            // tx_bytes and every LCD answered "tx parse
            // error: expected 2 wire type, got 3" — the '{'
            // byte. The inner TxRaw parses cleanly and the
            // signature verifies off-device; see
            // branches/IMPORTEDB4a-cosmos.md.)
            val txBytesB64 = Json
                .parseToJsonElement(output.serialized)
                .jsonObject["tx_bytes"]?.jsonPrimitive?.content
                ?: error("${chain.symbol} signing produced no tx_bytes")
            val txRaw = android.util.Base64.decode(
                txBytesB64, android.util.Base64.DEFAULT,
            )
            val txHash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(txRaw).joinToString("") { "%02X".format(it) }
            val signature = output.signature.toByteArray()
            check(signature.size == 64) {
                "${chain.symbol} signing produced ${signature.size} signature bytes, expected 64"
            }
            return CosmosPlan(
                feeBaseUnits = chain.feeBaseUnits,
                signedTxBase64 = txBytesB64,
                txHash = txHash,
                signatureHex = bytesToHex(signature),
            )
        } finally {
            priv.fill(0)
        }
    }

    // ---------- TON (R2) + Tron (R3, UPSTREAM-DATA Batch 4b) ----------

    /**
     * A signed TON external message, ready for toncenter's
     * sendBocReturnHash. [txHash] is the signer's message
     * hash (lowercase hex — the form the broadcast endpoint
     * reports); [signedBocBase64] is the base64 BOC of the
     * signed external message. The fee is NOT part of the
     * message (it is deducted from the balance), so it is
     * computed by the caller (estimateFee) after signing.
     */
    data class TonPlan(
        val signedBocBase64: String,
        val txHash: String,
    )

    /**
     * Signs a TON transfer with WalletCore (V4R2, mode 3 =
     * pay-gas-separately + ignore-errors, the @ton/ton
     * wallet standard). The message is one Transfer to
     * [toAddress] of [amountNano] nano-TON, signed with
     * the wallet's [sequenceNumber] and valid until
     * [expireAt] (unix seconds). The bounceable flag comes
     * from the recipient's address form (EQ… bounceable,
     * UQ… not; a raw "0:hex" address defaults bounceable).
     * The encoded output is validated as a BOC (magic
     * 0xb5ee9c72) before it is returned — the output is a
     * base64 string, and a wrong encoding assumption must
     * fail here, not at broadcast.
     */
    fun signTonTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        toAddress: String,
        amountNano: java.math.BigInteger,
        sequenceNumber: Long,
        expireAt: Long,
    ): TonPlan {
        val priv = KeyEngine.tonPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.tonPublicKeyBytes(mnemonic, accountIndex)
        try {
            val amountBytes = minimalBigEndian(amountNano)
            val transfer = wallet.core.jni.proto.TheOpenNetwork.Transfer.newBuilder()
                .setDest(toAddress)
                .setAmount(ByteString.copyFrom(amountBytes))
                .setMode(com.bawa.wallet.nonevm.TonChains.SEND_MODE)
                .setBounceable(com.bawa.wallet.nonevm.TonAddress.isBounceable(toAddress))
                .build()
            val input = wallet.core.jni.proto.TheOpenNetwork.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setPublicKey(ByteString.copyFrom(pub))
                .setSequenceNumber(sequenceNumber.toInt())
                .setExpireAt(expireAt.toInt())
                .setWalletVersion(wallet.core.jni.proto.TheOpenNetwork.WalletVersion.WALLET_V4_R2)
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
            check(bocBase64.isNotEmpty()) { "TON signing produced an empty encoded message" }
            // The encoded output must be a base64 BOC (magic
            // 0xb5ee9c72) — validated here, not at broadcast.
            val bocBytes = runCatching {
                android.util.Base64.decode(bocBase64, android.util.Base64.DEFAULT)
            }.getOrNull() ?: error("TON signing produced an unparseable encoded message")
            check(bocBytes.size >= 4 && bocBytes[0] == 0xb5.toByte() && bocBytes[1] == 0xee.toByte() &&
                bocBytes[2] == 0x9c.toByte() && bocBytes[3] == 0x72.toByte()) {
                "TON signing produced an encoded message without the BoC magic"
            }
            val txHash = bytesToHex(output.hash.toByteArray())
            check(txHash.length == 64) {
                "TON signing produced a ${txHash.length}-hex-char message hash, expected 64"
            }
            return TonPlan(signedBocBase64 = bocBase64, txHash = txHash)
        } finally {
            priv.fill(0)
        }
    }

    /**
     * A signed Tron transfer, ready for the full-node
     * broadcasttransaction endpoint. [signedJson] is the
     * signer's transaction JSON (txID + raw_data +
     * raw_data_hex + signature); [rawDataBytes] is the
     * raw_data size the fee model measures from. The fee
     * is computed by the caller from [rawDataBytes], the
     * sender's live resources and the live chain
     * parameters — it is not part of the signed
     * transaction.
     */
    data class TronPlan(
        val signedJson: String,
        val txId: String,
        val rawDataBytes: Int,
        val signatureHex: String,
    )

    /**
     * Signs a Tron TRX transfer with WalletCore. The
     * transaction references the live tip [block]
     * (ref_block_bytes = the block number's low 2 bytes,
     * ref_block_hash = the block ID's bytes 8..16 — both
     * computed by WalletCore from the header) and expires
     * 60 s after the block's timestamp. The caller
     * verifies the reference fields and the signature
     * off-device (see the branch file).
     */
    fun signTronTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountSun: Long,
        block: com.bawa.wallet.nonevm.TronBlock,
    ): TronPlan {
        // B25: native TRX transfer only; a contract call with
        // a fee_limit is a different, separately reviewed shape
        // and is never built by this entry point.
        require(amountSun > 0) { "amount must be positive" }
        require(block.number > 0 && block.timestampMs > 0) {
            "reference block must be present"
        }
        val priv = KeyEngine.utxoPrivateKeyBytes(
            mnemonic, accountIndex, CoinType.TRON, "m/44'/195'/0'/0",
        )
        try {
            val transfer = wallet.core.jni.proto.Tron.TransferContract.newBuilder()
                .setOwnerAddress(fromAddress)
                .setToAddress(toAddress)
                .setAmount(amountSun)
                .build()
            val header = wallet.core.jni.proto.Tron.BlockHeader.newBuilder()
                .setNumber(block.number)
                .setTimestamp(block.timestampMs)
                .setTxTrieRoot(ByteString.copyFrom(hexToBytes(block.txTrieRootHex)))
                .setParentHash(ByteString.copyFrom(hexToBytes(block.parentHashHex)))
                .setWitnessAddress(ByteString.copyFrom(hexToBytes(block.witnessAddressHex)))
                .setVersion(block.version)
                .build()
            val transaction = wallet.core.jni.proto.Tron.Transaction.newBuilder()
                .setTransfer(transfer)
                .setBlockHeader(header)
                .setTimestamp(block.timestampMs)
                .setExpiration(block.timestampMs + com.bawa.wallet.nonevm.TronChains.TX_EXPIRATION_MS)
                .build()
            val input = wallet.core.jni.proto.Tron.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setTransaction(transaction)
                .build()
            val output = AnySigner.sign(
                input, CoinType.TRON,
                wallet.core.jni.proto.Tron.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "TRX signing failed: ${output.errorMessage}"
            }
            val signedJson = output.json
            check(signedJson.isNotEmpty()) { "TRX signing produced an empty signed transaction" }
            // SigningOutput.id is raw bytes (the 32-byte txID),
            // not a string — hex-encode it here.
            val txId = bytesToHex(output.id.toByteArray())
            check(txId.length == 64) {
                "TRX signing produced a ${txId.length}-hex-char txid, expected 64"
            }
            val signature = output.signature.toByteArray()
            check(signature.size == 65) {
                "TRX signing produced ${signature.size} signature bytes, expected 65"
            }
            // The raw_data size the fee model measures from.
            val rawDataHex = Json.parseToJsonElement(signedJson)
                .jsonObject["raw_data_hex"]?.jsonPrimitive?.content
                ?: error("TRX signing produced no raw_data_hex")
            check(rawDataHex.length % 2 == 0) { "TRX raw_data_hex has an odd length" }
            return TronPlan(
                signedJson = signedJson,
                txId = txId,
                rawDataBytes = rawDataHex.length / 2,
                signatureHex = bytesToHex(signature),
            )
        } finally {
            priv.fill(0)
        }
    }

    // ---------- Sui (R4) + Aptos (R5, UPSTREAM-DATA Batch 4c) ----------

    /**
     * A signed Sui PaySui transfer, ready for the GraphQL
     * executeTransaction mutation. [unsignedTxBase64] is the
     * base64 BCS TransactionData; [signatureBase64] is the
     * base64 Sui signature (0x00 flag || 64-byte ed25519
     * signature || 32-byte public key); [txDigest] is the
     * base58 transaction digest (Blake2b-256 of intent ||
     * tx bytes — the value GraphQL reports and the
     * signature signs over). The fee is the gas-budget cap
     * ([SuiChains.GAS_BUDGET_MIST]), computed by the caller.
     */
    data class SuiPlan(
        val unsignedTxBase64: String,
        val signatureBase64: String,
        val txDigest: String,
        val gasBudgetMist: Long,
    )

    /**
     * Signs a Sui transfer with WalletCore (PaySui over the
     * account's Coin objects — the first input coin is also
     * the gas coin). [coins] are the spendable Coin objects
     * (objectId + version + base58 digest, as GraphQL
     * reports them); [gasBudgetMist] is the gas cap and
     * [referenceGasPrice] the live epoch price. The output
     * encodings are validated here, not at broadcast: the
     * unsigned tx must decode as non-empty base64, the
     * signature must decode to exactly 97 bytes starting
     * with the 0x00 ed25519 flag and ending with our public
     * key — a wrong encoding assumption must fail here.
     */
    fun signSuiTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountMist: Long,
        coins: List<com.bawa.wallet.nonevm.SuiCoinRef>,
        gasBudgetMist: Long,
        referenceGasPrice: Long,
    ): SuiPlan {
        // B25 decode-before-sign guards (Sui): refuse shapes a
        // review screen cannot meaningfully show before any
        // key is derived.
        require(coins.isNotEmpty()) { "Sui signing needs at least one Coin object" }
        require(amountMist > 0) { "amount must be positive" }
        require(gasBudgetMist > 0) { "gas budget must be positive" }
        require(referenceGasPrice > 0) { "reference gas price must be positive" }
        require(amountMist <= Long.MAX_VALUE - gasBudgetMist) {
            "amount plus gas budget overflows"
        }
        require(fromAddress.isNotBlank() && toAddress.isNotBlank()) {
            "sender and recipient must be present"
        }
        require(coins.all { it.objectId.isNotBlank() && it.digest.isNotBlank() && it.version >= 0 }) {
            "every coin needs an id, a digest and a valid version"
        }
        require(coins.distinctBy { it.objectId }.size == coins.size) {
            "duplicate coin objects cannot be spent twice"
        }
        val priv = KeyEngine.suiPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.suiPublicKeyBytes(mnemonic, accountIndex)
        try {
            val paySui = wallet.core.jni.proto.Sui.PaySui.newBuilder()
                .addAllInputCoins(
                    coins.map { coin ->
                        wallet.core.jni.proto.Sui.ObjectRef.newBuilder()
                            .setObjectId(coin.objectId)
                            .setVersion(coin.version)
                            .setObjectDigest(coin.digest)
                            .build()
                    },
                )
                .addRecipients(toAddress)
                .addAmounts(amountMist)
                .build()
            val input = wallet.core.jni.proto.Sui.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setSigner(fromAddress)
                .setPaySui(paySui)
                .setGasBudget(gasBudgetMist)
                .setReferenceGasPrice(referenceGasPrice)
                .build()
            val output = AnySigner.sign(
                input, CoinType.SUI,
                wallet.core.jni.proto.Sui.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "SUI signing failed: ${output.errorMessage}"
            }
            val unsignedTxBase64 = output.unsignedTx
            check(unsignedTxBase64.isNotEmpty()) { "SUI signing produced an empty unsigned tx" }
            val txBytes = runCatching {
                android.util.Base64.decode(unsignedTxBase64, android.util.Base64.DEFAULT)
            }.getOrNull() ?: error("SUI signing produced an unparseable unsigned tx")
            check(txBytes.isNotEmpty()) { "SUI signing produced empty unsigned tx bytes" }
            val signatureBase64 = output.signature
            check(signatureBase64.isNotEmpty()) { "SUI signing produced an empty signature" }
            val signatureBytes = runCatching {
                android.util.Base64.decode(signatureBase64, android.util.Base64.DEFAULT)
            }.getOrNull() ?: error("SUI signing produced an unparseable signature")
            // A Sui ed25519 signature is 1 flag byte + 64
            // signature bytes + 32 public-key bytes.
            check(signatureBytes.size == 97) {
                "SUI signing produced a ${signatureBytes.size}-byte signature, expected 97"
            }
            check(signatureBytes[0] == 0.toByte()) {
                "SUI signing produced a signature without the 0x00 ed25519 flag"
            }
            check(signatureBytes.copyOfRange(65, 97).contentEquals(pub)) {
                "SUI signing produced a signature whose public key is not ours"
            }
            return SuiPlan(
                unsignedTxBase64 = unsignedTxBase64,
                signatureBase64 = signatureBase64,
                txDigest = com.bawa.wallet.nonevm.SuiAddress.txDigest(txBytes),
                gasBudgetMist = gasBudgetMist,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * A signed Aptos transfer, ready for the fullnode's
     * POST /v1/transactions. [submissionJson] is the
     * signer's JSON submission (sender, sequence, gas,
     * expiration, 0x1::coin::transfer payload, ed25519
     * authenticator); [localPlanId] is a local correlation
     * key only (AptosAddress.localPlanId) — the
     * transaction hash exists only once the fullnode
     * reports it at broadcast, and nothing may track by a
     * locally computed value (OP-APTOS-HASH, 11 Dec 2026);
     * [encodedBase64] is the BCS signed transaction for
     * the offline verifier. The fee cap is
     * maxGasAmount × gasUnitPrice, computed by the caller.
     */
    data class AptosPlan(
        val submissionJson: String,
        val localPlanId: String,
        val encodedBase64: String,
        val signatureHex: String,
        val publicKeyHex: String,
        val rawTxBase64: String,
    ) {
        /**
         * Compatibility alias for callers not yet migrated
         * (WalletViewModel's pending-journal key, owned by
         * another worker this batch). It carries the
         * [localPlanId] — NOT a transaction hash, despite
         * the historical name. Remove once the VM reads
         * [localPlanId] directly.
         */
        @Deprecated("Not a transaction hash — use localPlanId; the node hash comes from broadcast")
        val txHash: String get() = localPlanId
    }

    /**
     * Signs an Aptos APT transfer with WalletCore (the
     * 0x1::coin::transfer entry function). The transaction
     * expires [expirationTimestampSecs] (unix seconds) and
     * runs on chain [chainId] (mainnet 1) at sequence
     * [sequenceNumber] with the gas cap [maxGasAmount] ×
     * [gasUnitPrice]. The output is validated here, not at
     * broadcast: the JSON submission must be non-empty,
     * the encoded transaction must be present, and
     * the authenticator must carry a 64-byte signature for
     * our 32-byte public key.
     */
    fun signAptosTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountOctas: Long,
        sequenceNumber: Long,
        maxGasAmount: Long,
        gasUnitPrice: Long,
        expirationTimestampSecs: Long,
    ): AptosPlan {
        // B25 decode-before-sign guards (Aptos): amount, gas
        // cap and expiry are bounded before any key is derived;
        // the fee cap multiplication must not overflow.
        require(amountOctas > 0) { "amount must be positive" }
        require(sequenceNumber >= 0) { "sequence number must not be negative" }
        require(maxGasAmount > 0) { "max gas amount must be positive" }
        require(gasUnitPrice > 0) { "gas unit price must be positive" }
        require(expirationTimestampSecs > 0) { "expiration must be in the future" }
        require(
            runCatching { Math.multiplyExact(maxGasAmount, gasUnitPrice) }.isSuccess,
        ) { "gas fee cap overflows" }
        require(fromAddress.isNotBlank() && toAddress.isNotBlank()) {
            "sender and recipient must be present"
        }
        val priv = KeyEngine.aptosPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.aptosPublicKeyBytes(mnemonic, accountIndex)
        try {
            val transfer = wallet.core.jni.proto.Aptos.TransferMessage.newBuilder()
                .setTo(toAddress)
                .setAmount(amountOctas)
                .build()
            val input = wallet.core.jni.proto.Aptos.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setSender(fromAddress)
                .setSequenceNumber(sequenceNumber)
                .setMaxGasAmount(maxGasAmount)
                .setGasUnitPrice(gasUnitPrice)
                .setExpirationTimestampSecs(expirationTimestampSecs)
                .setChainId(com.bawa.wallet.nonevm.AptosChains.CHAIN_ID)
                .setTransfer(transfer)
                .build()
            val output = AnySigner.sign(
                input, CoinType.APTOS,
                wallet.core.jni.proto.Aptos.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "APT signing failed: ${output.errorMessage}"
            }
            val submissionJson = output.json
            check(submissionJson.isNotEmpty()) { "APT signing produced an empty submission JSON" }
            val encodedBytes = output.encoded.toByteArray()
            check(encodedBytes.isNotEmpty()) { "APT signing produced empty encoded bytes" }
            val localPlanId = com.bawa.wallet.nonevm.AptosAddress.localPlanId(encodedBytes)
            val authenticator = output.authenticator
            val signature = authenticator.signature.toByteArray()
            check(signature.size == 64) {
                "APT signing produced a ${signature.size}-byte signature, expected 64"
            }
            val publicKey = authenticator.publicKey.toByteArray()
            check(publicKey.size == 32) {
                "APT signing produced a ${publicKey.size}-byte public key, expected 32"
            }
            check(publicKey.contentEquals(pub)) {
                "APT signing produced an authenticator whose public key is not ours"
            }
            return AptosPlan(
                submissionJson = submissionJson,
                localPlanId = localPlanId,
                encodedBase64 = android.util.Base64.encodeToString(
                    encodedBytes, android.util.Base64.NO_WRAP,
                ),
                signatureHex = bytesToHex(signature),
                publicKeyHex = bytesToHex(publicKey),
                rawTxBase64 = android.util.Base64.encodeToString(
                    output.rawTxn.toByteArray(), android.util.Base64.NO_WRAP,
                ),
            )
        } finally {
            priv.fill(0)
        }
    }

    // ---- R6 (UPSTREAM-DATA Batch 4d): XRP, NEAR, XLM, ALGO, DOT, ADA ----

    /**
     * A signed XRP payment, ready for the rippled
     * submit method. [signedTxHex] is the signed binary
     * blob; [txHash] is the SHA-512-half of that blob
     * (the form the ledger reports, uppercase hex).
     * [destinationTag] is the optional uint32 tag some
     * recipients (exchanges) require — it travels in
     * the payment, never in a side channel.
     */
    data class XrpPlan(
        val signedTxHex: String,
        val txHash: String,
        val feeDrops: Long,
        val sequence: Int,
        val lastLedgerSequence: Int,
    )

    fun signXrpTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountDrops: Long,
        destinationTag: Long?,
        feeDrops: Long,
        sequence: Int,
        lastLedgerSequence: Int,
    ): XrpPlan {
        // B25: destination tag is a uint32, the fee is bounded,
        // and LastLedgerSequence must be set so the payment
        // expires instead of staying submittable indefinitely.
        require(amountDrops > 0) { "amount must be positive" }
        require(feeDrops in 1L..1_000_000L) { "fee is outside the sane bound" }
        require(destinationTag == null || destinationTag in 0..0xFFFF_FFFFL) {
            "destination tag must fit in uint32"
        }
        require(sequence >= 0) { "sequence must not be negative" }
        require(lastLedgerSequence > 0) {
            "LastLedgerSequence must be set"
        }
        val priv = KeyEngine.xrpPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.xrpPublicKeyBytes(mnemonic, accountIndex)
        try {
            val payment = wallet.core.jni.proto.Ripple.OperationPayment.newBuilder()
                .setDestination(toAddress)
                .setAmount(amountDrops)
                .apply {
                    if (destinationTag != null) setDestinationTag(destinationTag)
                }
                .build()
            val input = wallet.core.jni.proto.Ripple.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setPublicKey(ByteString.copyFrom(pub))
                .setAccount(fromAddress)
                .setFee(feeDrops)
                .setSequence(sequence)
                .setLastLedgerSequence(lastLedgerSequence)
                // tfFullyCanonicalSig: the network requires
                // canonical signatures; WalletCore ORs this
                // in anyway, but the flag is part of the
                // signed transaction, so it is set here.
                .setFlags(0x80000000L)
                .setOpPayment(payment)
                .build()
            val output = AnySigner.sign(
                input, CoinType.XRP,
                wallet.core.jni.proto.Ripple.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "XRP signing failed: ${output.errorMessage}"
            }
            val encoded = output.encoded.toByteArray()
            check(encoded.isNotEmpty()) { "XRP signing produced empty encoded bytes" }
            val txHash = SinglesHash.hex(SinglesHash.sha512Half(encoded)).uppercase()
            return XrpPlan(
                signedTxHex = SinglesHash.hex(encoded),
                txHash = txHash,
                feeDrops = feeDrops,
                sequence = sequence,
                lastLedgerSequence = lastLedgerSequence,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * A signed NEAR transfer, ready for the RPC
     * broadcast_tx_async method. [signedTxBase64] is the
     * Borsh signed transaction; [txHash] is the SHA-256
     * of the unsigned transaction (the form the RPC
     * reports). [amountYocto] is a BigInteger — NEAR has
     * 24 decimals, so no Long can hold a whole-NEAR
     * amount at full precision.
     */
    data class NearPlan(
        val signedTxBase64: String,
        val txHash: String,
        val nonce: Long,
    )

    fun signNearTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        signerId: String,
        receiverId: String,
        amountYocto: java.math.BigInteger,
        nonce: Long,
        blockHash: ByteArray,
    ): NearPlan {
        // B25: this signer builds exactly one Transfer action.
        // AddKey/full-access-key actions are never produced
        // here; refuse malformed transfer shapes up front.
        require(amountYocto.signum() > 0) { "amount must be positive" }
        require(nonce > 0) { "nonce must be positive" }
        require(blockHash.size == 32) { "block hash must be 32 bytes" }
        require(signerId.isNotBlank() && receiverId.isNotBlank()) {
            "signer and receiver must be present"
        }
        val priv = KeyEngine.nearPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.nearPublicKeyBytes(mnemonic, accountIndex)
        try {
            val transfer = wallet.core.jni.proto.NEAR.Transfer.newBuilder()
                .setDeposit(ByteString.copyFrom(u128LittleEndian(amountYocto)))
                .build()
            val action = wallet.core.jni.proto.NEAR.Action.newBuilder()
                .setTransfer(transfer)
                .build()
            val input = wallet.core.jni.proto.NEAR.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setPublicKey(ByteString.copyFrom(pub))
                .setSignerId(signerId)
                .setNonce(nonce)
                .setReceiverId(receiverId)
                .setBlockHash(ByteString.copyFrom(blockHash))
                .addActions(action)
                .build()
            val output = AnySigner.sign(
                input, CoinType.NEAR,
                wallet.core.jni.proto.NEAR.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "NEAR signing failed: ${output.errorMessage}"
            }
            val signed = output.signedTransaction.toByteArray()
            check(signed.isNotEmpty()) { "NEAR signing produced empty signed bytes" }
            val hash = output.hash.toByteArray()
            check(hash.size == 32) {
                "NEAR signing produced a ${hash.size}-byte hash, expected 32"
            }
            return NearPlan(
                signedTxBase64 = android.util.Base64.encodeToString(signed, android.util.Base64.NO_WRAP),
                txHash = SinglesHash.hex(hash),
                nonce = nonce,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * A signed Stellar transaction, ready for Horizon's
     * POST /transactions. [signedEnvelopeBase64] is the
     * base64 TransactionEnvelope XDR (the output's
     * signature field — WalletCore 4.8.4 returns the
     * whole envelope, not the bare signature); [txHash]
     * is computed here from the envelope by the XDR
     * walker below (network ID ‖ envelope type ‖ tx),
     * so the journal and the review carry the hash the
     * network will report. When [destinationExists] is
     * false the operation is a create-account with
     * [amountStroops] as the starting balance (an XLM
     * payment to an absent account is rejected by the
     * network); otherwise it is a plain payment. The
     * asset is always native XLM. [memoText] is the
     * optional text memo — some recipients (exchanges)
     * require one, and the form warns about it.
     */
    data class StellarPlan(
        val signedEnvelopeBase64: String,
        val txHash: String,
        val feeStroops: Int,
        val sequence: Long,
    )

    fun signStellarTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountStroops: Long,
        memoText: String?,
        sequence: Long,
        feeStroops: Int,
        destinationExists: Boolean,
    ): StellarPlan {
        require(memoText == null || memoText.toByteArray(Charsets.UTF_8).size <= 28) {
            "Stellar memo text is at most 28 bytes"
        }
        val priv = KeyEngine.xlmPrivateKeyBytes(mnemonic, accountIndex)
        try {
            // Native XLM is an empty Asset (no issuer, no
            // code) in WalletCore's Stellar proto.
            val nativeAsset = wallet.core.jni.proto.Stellar.Asset.newBuilder().build()
            val inputBuilder = wallet.core.jni.proto.Stellar.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setAccount(fromAddress)
                .setFee(feeStroops)
                .setSequence(sequence)
                .setPassphrase(StellarService.NETWORK_PASSPHRASE)
            if (memoText != null) {
                inputBuilder.setMemoText(
                    wallet.core.jni.proto.Stellar.MemoText.newBuilder()
                        .setText(memoText)
                        .build(),
                )
            } else {
                inputBuilder.setMemoVoid(
                    wallet.core.jni.proto.Stellar.MemoVoid.newBuilder().build(),
                )
            }
            if (destinationExists) {
                inputBuilder.setOpPayment(
                    wallet.core.jni.proto.Stellar.OperationPayment.newBuilder()
                        .setDestination(toAddress)
                        .setAsset(nativeAsset)
                        .setAmount(amountStroops)
                        .build(),
                )
            } else {
                inputBuilder.setOpCreateAccount(
                    wallet.core.jni.proto.Stellar.OperationCreateAccount.newBuilder()
                        .setDestination(toAddress)
                        .setAmount(amountStroops)
                        .build(),
                )
            }
            val output = AnySigner.sign(
                inputBuilder.build(), CoinType.STELLAR,
                wallet.core.jni.proto.Stellar.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "XLM signing failed: ${output.errorMessage}"
            }
            val envelope = output.signature
            check(envelope.isNotEmpty()) { "XLM signing produced an empty envelope" }
            val envelopeBytes = runCatching {
                android.util.Base64.decode(envelope, android.util.Base64.DEFAULT)
            }.getOrNull() ?: error("XLM signing produced an unparseable envelope")
            check(envelopeBytes.isNotEmpty()) { "XLM signing produced empty envelope bytes" }
            val txHash = stellarTxHash(envelopeBytes, StellarService.NETWORK_PASSPHRASE)
            return StellarPlan(
                signedEnvelopeBase64 = envelope,
                txHash = txHash,
                feeStroops = feeStroops,
                sequence = sequence,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * The Stellar transaction hash for a base64
     * TransactionEnvelope: SHA-256(network ID ‖ 0x00000002
     * ‖ transaction XDR), where the network ID is
     * SHA-256 of the network passphrase. The envelope is
     * [type:4][tx:variable][signatures]; the tx length is
     * found by walking exactly the two operation shapes
     * this wallet ever signs (create-account, payment,
     * native asset only, no time bounds, source account
     * always the ed25519 account). Any other shape fails
     * loudly here instead of producing a wrong hash.
     * The envelope type is taken from the bytes:
     * WalletCore signs a V0 envelope (type 0 — the
     * first int32 of output.signature's decoded bytes),
     * not a v1 envelope (type 2); found by the B4d
     * instrumented run. In V0 only the TRANSACTION
     * source is a bare 32-byte ed25519 key; every
     * OPERATION account (op source, create-account
     * destination, payment destination) is an AccountID
     * union — a 4-byte discriminant (0) plus the key —
     * so the walker reads those with muxedAccount()
     * exactly as in v1. (The first V0 walker read them
     * bare and landed 4 bytes short, producing a
     * garbage asset type; found by the B4d re-run.)
     * THE HASH IS THE V1 HASH EVEN FOR A V0 ENVELOPE:
     * the Stellar XDR spec says "Use
     * ENVELOPE_TYPE_TX to sign ENVELOPE_TYPE_TX_V0" —
     * a V0 transaction is signed (and identified) as
     * its V1 conversion, and the signature in
     * WalletCore's envelope verifies only over that
     * V1 hash (proven offline by the Python verifier
     * over both signed artefacts). The V1 conversion
     * of a V0 tx is the V0 bytes with the 4-byte
     * ed25519 key-type prefix (0) prepended to the
     * source key; TimeBounds and Preconditions encode
     * identically when absent, and the operation
     * accounts are unions in both forms. So the
     * preimage is always networkId || 0x00000002 ||
     * the V1-form tx bytes.
     */
    fun stellarTxHash(envelopeBytes: ByteArray, passphrase: String): String {
        val reader = StellarXdrReader(envelopeBytes)
        val type = reader.int32()
        require(type == 0 || type == 2) { "Stellar envelope type is $type, expected 0 (V0) or 2 (ENVELOPE_TYPE_TX)" }
        val txStart = reader.position
        if (type == 0) {
            reader.fixedBytes(32) // V0 source account: bare ed25519 key
        } else {
            reader.muxedAccount() // v1 source account
        }
        reader.int32() // fee
        reader.int64() // sequence number
        if (type == 0) {
            val hasTimeBounds = reader.int32()
            require(hasTimeBounds == 0) { "Stellar V0 tx has time bounds, unsupported by the walker" }
        } else {
            val preconditions = reader.int32()
            require(preconditions == 0) { "Stellar tx has preconditions, unsupported by the walker" }
        }
        when (val memoType = reader.int32()) {
            0 -> Unit // void
            1 -> reader.bytes() // text
            2 -> reader.int64() // id
            3, 4 -> reader.fixedBytes(32) // hash / return hash
            else -> error("Stellar memo type $memoType unsupported by the walker")
        }
        val opCount = reader.int32()
        require(opCount == 1) { "Stellar tx has $opCount operations, expected 1" }
        val hasSource = reader.int32()
        // V0 op accounts are AccountID unions (like
        // v1 muxed accounts); only the V0 TRANSACTION
        // source is a bare key.
        if (hasSource != 0) reader.muxedAccount()
        when (val opType = reader.int32()) {
            0 -> { // create account
                reader.muxedAccount()
                reader.int64() // starting balance
            }
            1 -> { // payment
                reader.muxedAccount()
                when (val assetType = reader.int32()) {
                    0 -> Unit // native
                    1 -> { reader.fixedBytes(4); reader.fixedBytes(32) }
                    2 -> { reader.fixedBytes(12); reader.fixedBytes(32) }
                    else -> error("Stellar asset type $assetType unsupported by the walker")
                }
                reader.int64() // amount
            }
            else -> error("Stellar operation type $opType unsupported by the walker")
        }
        val ext = reader.int32()
        require(ext == 0) { "Stellar tx has a non-zero extension, unsupported by the walker" }
        val txBytes = envelopeBytes.copyOfRange(txStart, reader.position)
        val networkId = SinglesHash.sha256(passphrase.toByteArray(Charsets.UTF_8))
        // The preimage is ALWAYS the V1 form: a V0 tx
        // is converted by prepending the 4-byte ed25519
        // key-type prefix to its bare source key (see
        // the doc comment above). A V1 envelope is
        // already in V1 form.
        val v1TxBytes = if (type == 0) byteArrayOf(0, 0, 0, 0) + txBytes else txBytes
        val preimage = networkId +
            byteArrayOf(0, 0, 0, 2) +
            v1TxBytes
        return SinglesHash.hex(SinglesHash.sha256(preimage))
    }

    /** A minimal big-endian XDR reader for the Stellar hash walker. */
    private class StellarXdrReader(private val bytes: ByteArray) {
        var position: Int = 0
            private set

        fun int32(): Int {
            require(position + 4 <= bytes.size) { "Stellar XDR truncated at int32" }
            val value = ((bytes[position].toInt() and 0xff) shl 24) or
                ((bytes[position + 1].toInt() and 0xff) shl 16) or
                ((bytes[position + 2].toInt() and 0xff) shl 8) or
                (bytes[position + 3].toInt() and 0xff)
            position += 4
            return value
        }

        fun int64(): Long {
            require(position + 8 <= bytes.size) { "Stellar XDR truncated at int64" }
            var value = 0L
            repeat(8) { value = (value shl 8) or (bytes[position + it].toLong() and 0xff) }
            position += 8
            return value
        }

        fun fixedBytes(count: Int): ByteArray {
            require(position + count <= bytes.size) { "Stellar XDR truncated at $count bytes" }
            val out = bytes.copyOfRange(position, position + count)
            position += count
            return out
        }

        /** A length-prefixed opaque (4-byte length, 4-byte padded). */
        fun bytes(): ByteArray {
            val length = int32()
            require(length >= 0) { "Stellar XDR has a negative length" }
            val out = fixedBytes(length)
            val padding = (4 - (length % 4)) % 4
            fixedBytes(padding)
            return out
        }

        /** A MuxedAccount: discriminant 0 (ed25519, 32 bytes) or 1 (med25519, 8 + 32). */
        fun muxedAccount() {
            when (val discriminant = int32()) {
                0 -> fixedBytes(32)
                1 -> { fixedBytes(8); fixedBytes(32) }
                else -> error("Stellar muxed-account type $discriminant unsupported by the walker")
            }
        }
    }

    /**
     * A signed Algorand payment, ready for algod's
     * POST /v2/transactions. [signedTxBase64] is the
     * msgpack signed transaction; [txId] is the
     * network txid (base32 of SHA-512/256("TX" ‖ unsigned
     * msgpack)), recovered here by stripping the
     * signature entry from the signed msgpack — the
     * node is the authority on broadcast, and the
     * offline verifier recomputes it independently.
     * [firstRound]/[lastRound] bound the transaction's
     * validity window (1000 rounds, from the live
     * transaction params).
     */
    data class AlgorandPlan(
        val signedTxBase64: String,
        val txId: String,
        val feeMicroAlgos: Long,
    )

    fun signAlgorandTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        toAddress: String,
        amountMicroAlgos: Long,
        firstRound: Long,
        lastRound: Long,
        feeMicroAlgos: Long,
        genesisHash: ByteArray,
        genesisId: String,
    ): AlgorandPlan {
        val priv = KeyEngine.algoPrivateKeyBytes(mnemonic, accountIndex)
        val pub = KeyEngine.algoPublicKeyBytes(mnemonic, accountIndex)
        try {
            val transfer = wallet.core.jni.proto.Algorand.Transfer.newBuilder()
                .setToAddress(toAddress)
                .setAmount(amountMicroAlgos)
                .build()
            val input = wallet.core.jni.proto.Algorand.SigningInput.newBuilder()
                .setPrivateKey(ByteString.copyFrom(priv))
                .setPublicKey(ByteString.copyFrom(pub))
                .setGenesisId(genesisId)
                .setGenesisHash(ByteString.copyFrom(genesisHash))
                .setFirstRound(firstRound)
                .setLastRound(lastRound)
                .setFee(feeMicroAlgos)
                .setTransfer(transfer)
                .build()
            val output = AnySigner.sign(
                input, CoinType.ALGORAND,
                wallet.core.jni.proto.Algorand.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "ALGO signing failed: ${output.errorMessage}"
            }
            val encoded = output.encoded.toByteArray()
            check(encoded.isNotEmpty()) { "ALGO signing produced empty encoded bytes" }
            val txId = algorandTxId(encoded)
            check(txId.isNotEmpty()) {
                "ALGO signing produced a msgpack whose txid cannot be recovered — refusing to guess"
            }
            return AlgorandPlan(
                signedTxBase64 = android.util.Base64.encodeToString(encoded, android.util.Base64.NO_WRAP),
                txId = txId,
                feeMicroAlgos = feeMicroAlgos,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * The Algorand txid for signed msgpack bytes: strip
     * the "sig" entry from the canonical map and hash
     * "TX" ‖ the unsigned msgpack with SHA-512/256,
     * base32-encoded. The signed map is a fixmap whose
     * keys sort canonically (amt, fee, fv, gen, gh, lv,
     * rcv, sig, snd, type — "sig" is second-to-last) and
     * whose signature value is a 64-byte bin (0xc4 0x40).
     * Anything else — a different map size, a missing
     * marker, a non-bin signature — returns "" and the
     * caller refuses, rather than producing a wrong txid.
     */
    /**
     * The txid of a signed Algorand transaction: the
     * Base32 of SHA-512/256("TX" || the raw bytes of
     * the "txn" value inside the signed blob). The
     * signed blob is a TWO-entry fixmap {sig, txn}
     * (0x82) — the earlier 10-entry assumption was
     * wrong and the signer refuses by design; found by
     * the B4d instrumented run. A small msgpack value
     * skipper locates the "txn" entry's raw range so
     * the digest is computed over exactly the bytes
     * the node hashes.
     */
    fun algorandTxId(signedMsgpack: ByteArray): String {
        if (signedMsgpack.isEmpty()) return ""
        val first = signedMsgpack[0].toInt() and 0xff
        val entries = when {
            first in 0x80..0x8f -> first - 0x80
            first == 0xde -> if (signedMsgpack.size >= 3) ((signedMsgpack[1].toInt() and 0xff) shl 8) or (signedMsgpack[2].toInt() and 0xff) else return ""
            else -> return ""
        }
        var pos = if (first == 0xde) 3 else 1
        var txnStart = -1
        var txnEnd = -1
        repeat(entries) {
            val keyEnd = skipMsgpackValue(signedMsgpack, pos) ?: return ""
            val keyBytes = signedMsgpack.copyOfRange(pos, keyEnd)
            val isTxnKey = keyBytes.size == 4 &&
                (keyBytes[0].toInt() and 0xff) == 0xa3 &&
                keyBytes[1] == 't'.code.toByte() &&
                keyBytes[2] == 'x'.code.toByte() &&
                keyBytes[3] == 'n'.code.toByte()
            pos = keyEnd
            val valueEnd = skipMsgpackValue(signedMsgpack, pos) ?: return ""
            if (isTxnKey) {
                txnStart = pos
                txnEnd = valueEnd
            }
            pos = valueEnd
        }
        if (txnStart < 0) return ""
        val txnRaw = signedMsgpack.copyOfRange(txnStart, txnEnd)
        val digest = SinglesHash.sha512256(byteArrayOf('T'.code.toByte(), 'X'.code.toByte()) + txnRaw)
        return Base32.encode(digest)
    }

    /** The end position (exclusive) of the msgpack value starting at [pos], or null. */
    private fun skipMsgpackValue(bytes: ByteArray, pos: Int): Int? {
        if (pos >= bytes.size) return null
        val b = bytes[pos].toInt() and 0xff
        return when {
            b < 0x80 || b >= 0xe0 -> pos + 1 // positive / negative fixint
            b in 0x80..0x8f -> { // fixmap
                var p = pos + 1
                repeat((b - 0x80) * 2) { p = skipMsgpackValue(bytes, p) ?: return null }
                p
            }
            b in 0x90..0x9f -> { // fixarray
                var p = pos + 1
                repeat(b - 0x90) { p = skipMsgpackValue(bytes, p) ?: return null }
                p
            }
            b in 0xa0..0xbf -> pos + 1 + (b - 0xa0) // fixstr
            b == 0xc0 || b == 0xc2 || b == 0xc3 -> pos + 1 // nil / bool
            b == 0xc4 -> binLen(bytes, pos, 1) // bin8
            b == 0xc5 -> binLen(bytes, pos, 2) // bin16
            b == 0xc6 -> binLen(bytes, pos, 4) // bin32
            b == 0xc7 -> extLen(bytes, pos, 1) // ext8
            b == 0xc8 -> extLen(bytes, pos, 2) // ext16
            b == 0xc9 -> extLen(bytes, pos, 4) // ext32
            b == 0xca -> pos + 5 // float32
            b == 0xcb -> pos + 9 // float64
            b == 0xcc || b == 0xd0 -> pos + 2 // uint8 / int8
            b == 0xcd || b == 0xd1 -> pos + 3 // uint16 / int16
            b == 0xce || b == 0xd2 -> pos + 5 // uint32 / int32
            b == 0xcf || b == 0xd3 -> pos + 9 // uint64 / int64
            b == 0xd4 -> pos + 3 // fixext1
            b == 0xd5 -> pos + 4 // fixext2
            b == 0xd6 -> pos + 6 // fixext4
            b == 0xd7 -> pos + 10 // fixext8
            b == 0xd8 -> pos + 18 // fixext16
            b == 0xd9 -> strLen(bytes, pos, 1) // str8
            b == 0xda -> strLen(bytes, pos, 2) // str16
            b == 0xdb -> strLen(bytes, pos, 4) // str32
            b == 0xdc -> arrayLen(bytes, pos, 2) // array16
            b == 0xdd -> arrayLen(bytes, pos, 4) // array32
            b == 0xde -> mapLen(bytes, pos, 2) // map16
            b == 0xdf -> mapLen(bytes, pos, 4) // map32
            else -> null
        }
    }

    private fun readBigEndian(bytes: ByteArray, pos: Int, len: Int): Int? {
        if (pos + len > bytes.size) return null
        var value = 0
        for (i in 0 until len) value = (value shl 8) or (bytes[pos + i].toInt() and 0xff)
        return value
    }

    private fun binLen(bytes: ByteArray, pos: Int, lenBytes: Int): Int? =
        readBigEndian(bytes, pos + 1, lenBytes)?.let { pos + 1 + lenBytes + it }

    private fun strLen(bytes: ByteArray, pos: Int, lenBytes: Int): Int? = binLen(bytes, pos, lenBytes)

    private fun extLen(bytes: ByteArray, pos: Int, lenBytes: Int): Int? =
        readBigEndian(bytes, pos + 1, lenBytes)?.let { pos + 1 + lenBytes + 1 + it }

    private fun arrayLen(bytes: ByteArray, pos: Int, lenBytes: Int): Int? {
        val count = readBigEndian(bytes, pos + 1, lenBytes) ?: return null
        var p = pos + 1 + lenBytes
        repeat(count) { p = skipMsgpackValue(bytes, p) ?: return null }
        return p
    }

    private fun mapLen(bytes: ByteArray, pos: Int, lenBytes: Int): Int? {
        val count = readBigEndian(bytes, pos + 1, lenBytes) ?: return null
        var p = pos + 1 + lenBytes
        repeat(count * 2) { p = skipMsgpackValue(bytes, p) ?: return null }
        return p
    }

    /**
     * A signed Polkadot (Asset Hub) balance transfer,
     * ready for author_submitExtrinsic. [signedExtrinsicHex]
     * is the SCALE signed extrinsic; [txHash] is
     * Blake2b-256 of the extrinsic (the form the node
     * reports). The call is Balances.transfer_allow_death
     * (pallet 10, call 0 on Asset Hub — confirmed against
     * live Asset Hub blocks on 9 Dec 2026); the era is
     * mortal over [eraPeriod] blocks from [eraBlockNumber].
     * [valuePlancks] is a BigInteger — DOT has 10
     * decimals, so a whole-DOT amount at full precision
     * does not fit a Long.
     *
     * The extrinsic is assembled BY HAND here, not via
     * WalletCore's Polkadot proto signer: the 4.8.4 proto
     * signer omits the CheckMetadataHash mode byte from
     * the signed extra, so its extrinsics panic Asset
     * Hub's validate_transaction (wasm trap, RPC error
     * 1002) on spec 2007000 — proven in the B4d
     * reconciliation (10 Dec 2026) by byte-insertion and
     * by this hand-built construction being accepted up
     * to the fee check (1010, inability to pay) with a
     * valid signature. The signed payload is
     * call ‖ extra ‖ additional, where extra is
     * era ‖ compact(nonce) ‖ compact(tip=0) ‖
     * assetId(0x00 = native) ‖ metadataMode(0x00 =
     * disabled) and additional is specVersion(LE32) ‖
     * transactionVersion(LE32) ‖ genesisHash ‖
     * blockHash ‖ metadataAdditional(0x00). The account
     * key is SLIP-0010 ed25519 (WalletCore's Polkadot
     * derivation), so the MultiSignature is the ed25519
     * variant (0x00). The offline verifier
     * (importedb4d-verify-sigs.py) checks the whole
     * construction, signature included.
     */
    data class PolkadotPlan(
        val signedExtrinsicHex: String,
        val txHash: String,
        val nonce: Long,
    )

    fun signPolkadotTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        toAddress: String,
        valuePlancks: java.math.BigInteger,
        nonce: Long,
        specVersion: Int,
        transactionVersion: Int,
        blockHash: ByteArray,
        genesisHash: ByteArray,
        eraBlockNumber: Long,
        eraPeriod: Long,
    ): PolkadotPlan {
        require(blockHash.size == 32 && genesisHash.size == 32) {
            "DOT block and genesis hashes must be 32 bytes"
        }
        require(nonce >= 0) { "DOT nonce must be non-negative" }
        val priv = KeyEngine.dotPrivateKeyBytes(mnemonic, accountIndex)
        try {
            val pub = KeyEngine.dotPublicKeyBytes(mnemonic, accountIndex)
            val decoded = Ss58Address.decode(toAddress)
                ?: error("DOT destination is not a valid SS58 address")
            require(decoded.first == Ss58Address.POLKADOT_PREFIX) {
                "DOT destination SS58 prefix is ${decoded.first}, expected 0"
            }
            // Balances.transfer_allow_death call:
            // pallet ‖ call ‖ MultiAddress::Id ‖ compact(value).
            val call = byteArrayOf(
                PolkadotStorage.BALANCES_PALLET_INDEX.toByte(),
                PolkadotStorage.TRANSFER_ALLOW_DEATH_CALL_INDEX.toByte(),
                0,
            ) + decoded.second + scaleCompact(valuePlancks)
            val extra = mortalEraBytes(eraPeriod, eraBlockNumber) +
                scaleCompact(java.math.BigInteger.valueOf(nonce)) +
                byteArrayOf(0) + // tip = 0 (compact)
                byteArrayOf(0) + // ChargeAssetTxPayment assetId: None (native)
                byteArrayOf(0) // CheckMetadataHash mode: disabled
            val additional = u32LittleEndian(specVersion) +
                u32LittleEndian(transactionVersion) +
                genesisHash + blockHash +
                byteArrayOf(0) // CheckMetadataHash additional: None
            val payload = call + extra + additional
            val toSign = if (payload.size > 256) {
                SinglesHash.blake2b256(payload)
            } else {
                payload
            }
            val signature = wallet.core.jni.PrivateKey(priv)
                .sign(toSign, wallet.core.jni.Curve.ED25519)
            check(signature.size == 64) {
                "DOT signing produced a ${signature.size}-byte signature, expected 64"
            }
            val body = byteArrayOf(0x84.toByte()) + // signed, version 4
                byteArrayOf(0) + pub + // MultiAddress::Id(signer)
                byteArrayOf(0) + signature + // MultiSignature::Ed25519
                extra + call
            val encoded = scaleCompact(
                java.math.BigInteger.valueOf(body.size.toLong()),
            ) + body
            return PolkadotPlan(
                signedExtrinsicHex = SinglesHash.hex(encoded),
                txHash = SinglesHash.hex(SinglesHash.blake2b256(encoded)),
                nonce = nonce,
            )
        } finally {
            priv.fill(0)
        }
    }

    /** SCALE compact encoding of a non-negative integer. */
    fun scaleCompact(value: java.math.BigInteger): ByteArray {
        require(value.signum() >= 0) { "SCALE compact cannot encode a negative value" }
        return when {
            value < java.math.BigInteger.valueOf(64) ->
                byteArrayOf((value.toInt() shl 2).toByte())
            value < java.math.BigInteger.valueOf(16384) -> {
                val v = (value.toInt() shl 2) or 1
                byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte())
            }
            value < java.math.BigInteger.valueOf(1 shl 30) -> {
                val v = (value.toLong() shl 2) or 2
                byteArrayOf(
                    (v and 0xff).toByte(), ((v shr 8) and 0xff).toByte(),
                    ((v shr 16) and 0xff).toByte(), ((v shr 24) and 0xff).toByte(),
                )
            }
            else -> {
                val le = littleEndianBytes(value)
                byteArrayOf((((le.size - 4) shl 2) or 3).toByte()) + le
            }
        }
    }

    /** The little-endian bytes of a non-negative integer (no sign byte). */
    private fun littleEndianBytes(value: java.math.BigInteger): ByteArray {
        val be = minimalBigEndian(value)
        return ByteArray(be.size) { be[be.size - 1 - it] }
    }

    private fun u32LittleEndian(value: Int): ByteArray = byteArrayOf(
        (value and 0xff).toByte(), ((value shr 8) and 0xff).toByte(),
        ((value shr 16) and 0xff).toByte(), ((value shr 24) and 0xff).toByte(),
    )

    /**
     * The 2-byte SCALE mortal era for [period] (a power
     * of two, 4..65536) anchored at [blockNumber]:
     * encoded = (log2(period) − 1) + ((phase / quantize)
     * << 4), phase = blockNumber mod period, quantize =
     * max(period >> 12, 1) — the standard Substrate
     * MortalEra encoding.
     */
    fun mortalEraBytes(period: Long, blockNumber: Long): ByteArray {
        require(period in 4..65536 && (period and (period - 1)) == 0L) {
            "DOT era period must be a power of two in [4, 65536]"
        }
        val phase = blockNumber % period
        val quantize = maxOf(period shr 12, 1L)
        val encoded = (period.countTrailingZeroBits() - 1) +
            ((phase / quantize).toInt() shl 4)
        return byteArrayOf(
            (encoded and 0xff).toByte(), ((encoded shr 8) and 0xff).toByte(),
        )
    }

    /**
     * A signed Cardano transfer, ready for Koios
     * POST /submittx. [signedTxHex] is the CBOR signed
     * transaction; [txId] is the Blake2b-256 of the
     * transaction body (the form the network reports);
     * [feeLovelace] is the fee the WalletCore plan
     * computed from the live min-fee parameters. The
     * plan runs first (AnySigner.plan over the Koios
     * UTXOs) and its selected UTXOs are what gets
     * signed — signing any other set would build a
     * transaction the plan did not validate.
     */
    data class CardanoPlan(
        val signedTxHex: String,
        val txId: String,
        val feeLovelace: Long,
    )

    data class CardanoUtxoInput(
        val txHashHex: String,
        val outputIndex: Long,
        val amountLovelace: Long,
        val address: String,
    )

    fun planAndSignCardanoTransfer(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        fromAddress: String,
        toAddress: String,
        amountLovelace: Long,
        utxos: List<CardanoUtxoInput>,
        ttl: Long,
    ): CardanoPlan {
        // B25 decode-before-sign guards (Cardano): amount, TTL
        // and every input are bounded before any key is
        // derived; the plan fee is bounded against the inputs
        // below, before signing.
        require(utxos.isNotEmpty()) { "Cardano signing needs at least one UTXO" }
        require(amountLovelace > 0) { "amount must be positive" }
        require(ttl > 0) { "ttl must be positive" }
        require(fromAddress.isNotBlank() && toAddress.isNotBlank()) {
            "sender and recipient must be present"
        }
        require(
            utxos.all {
                it.amountLovelace > 0 && it.outputIndex >= 0 &&
                    it.address.isNotBlank() &&
                    it.txHashHex.length == 64 &&
                    it.txHashHex.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
            },
        ) { "every UTXO needs a positive amount, a valid index, an address and a 32-byte tx hash" }
        require(
            utxos.distinctBy { it.txHashHex.lowercase() to it.outputIndex }.size == utxos.size,
        ) { "duplicate UTXOs cannot be spent twice" }
        val totalInputLovelace = utxos.sumOf { it.amountLovelace }
        require(totalInputLovelace >= amountLovelace) {
            "amount exceeds the selected inputs"
        }
        val priv = KeyEngine.adaPrivateKeyBytes(mnemonic, accountIndex)
        try {
            val txInputs = utxos.map { utxo ->
                wallet.core.jni.proto.Cardano.TxInput.newBuilder()
                    .setOutPoint(
                        wallet.core.jni.proto.Cardano.OutPoint.newBuilder()
                            .setTxHash(ByteString.copyFrom(hexToBytes(utxo.txHashHex)))
                            .setOutputIndex(utxo.outputIndex)
                            .build(),
                    )
                    .setAddress(utxo.address)
                    .setAmount(utxo.amountLovelace)
                    .build()
            }
            val transfer = wallet.core.jni.proto.Cardano.Transfer.newBuilder()
                .setToAddress(toAddress)
                .setChangeAddress(fromAddress)
                .setAmount(amountLovelace)
                .build()
            val planInput = wallet.core.jni.proto.Cardano.SigningInput.newBuilder()
                .addAllUtxos(txInputs)
                .addPrivateKey(ByteString.copyFrom(priv))
                .setTransferMessage(transfer)
                .setTtl(ttl)
                .build()
            val plan = AnySigner.plan(
                planInput, CoinType.CARDANO,
                wallet.core.jni.proto.Cardano.TransactionPlan.parser(),
            )
            check(plan.error == wallet.core.jni.proto.Common.SigningError.OK) {
                "ADA planning failed: ${plan.error}"
            }
            check(plan.fee in 0..totalInputLovelace) {
                "ADA planned fee is outside the selected inputs"
            }
            check(amountLovelace <= totalInputLovelace - plan.fee) {
                "ADA amount plus fee exceeds the selected inputs"
            }
            val signInput = wallet.core.jni.proto.Cardano.SigningInput.newBuilder()
                .addAllUtxos(plan.utxosList)
                .addPrivateKey(ByteString.copyFrom(priv))
                .setTransferMessage(transfer)
                .setTtl(ttl)
                .setPlan(plan)
                .build()
            val output = AnySigner.sign(
                signInput, CoinType.CARDANO,
                wallet.core.jni.proto.Cardano.SigningOutput.parser(),
            )
            check(output.errorMessage.isNullOrEmpty()) {
                "ADA signing failed: ${output.errorMessage}"
            }
            val encoded = output.encoded.toByteArray()
            check(encoded.isNotEmpty()) { "ADA signing produced empty encoded bytes" }
            val txId = output.txId.toByteArray()
            check(txId.size == 32) {
                "ADA signing produced a ${txId.size}-byte txid, expected 32"
            }
            return CardanoPlan(
                signedTxHex = SinglesHash.hex(encoded),
                txId = SinglesHash.hex(txId),
                feeLovelace = plan.fee,
            )
        } finally {
            priv.fill(0)
        }
    }

    /** The 16-byte little-endian encoding of a non-negative 128-bit amount (NEAR deposit). */
    private fun u128LittleEndian(amount: java.math.BigInteger): ByteArray {
        require(amount.signum() >= 0) { "amount must be non-negative" }
        require(amount.bitLength() <= 128) { "amount does not fit in 128 bits" }
        val bigEndian = minimalBigEndian(amount)
        val out = ByteArray(16)
        for (i in bigEndian.indices) {
            out[i] = bigEndian[bigEndian.size - 1 - i]
        }
        return out
    }

    /** The minimal big-endian bytes of a non-negative amount (no sign-extension zero byte). */
    private fun minimalBigEndian(amount: java.math.BigInteger): ByteArray {
        require(amount.signum() >= 0) { "amount must be non-negative" }
        val bytes = amount.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "hex must have an even length" }
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }
}
