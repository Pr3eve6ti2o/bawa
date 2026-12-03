package com.bawa.wallet.core

import com.google.protobuf.ByteString
import java.math.BigInteger
import wallet.core.jni.proto.Bitcoin
import wallet.core.jni.proto.Ethereum
import wallet.core.jni.proto.Tron

/**
 * DA-015: the payload binding signFrozenPayload promises.
 *
 * The interface (WalletEngine.kt) says signFrozenPayload "verifies the
 * payload binding" and "verifies these fields against the bytes it
 * will sign" — but the implementation checked only a non-blank summary
 * string, chain != TON, and address format. network, assetId, amount,
 * feeEstimate, maxFee were never read, and derivationPath was passed
 * unchecked to getKey, so any path — any account — was signable, and
 * whatever protobuf bytes the caller supplied were signed.
 *
 * This object is the binding, split out of the engine so it is
 * unit-testable on the JVM without the native Trust Wallet Core
 * library (CoreWalletEngine's init loads the .so, so no JVM test can
 * construct it). The engine's job is reduced to: check the path,
 * fetch the key, derive the sender address from the key's public key,
 * then call parseSigningInput + verify here, and only then sign.
 *
 * What is verified, field by field:
 * - network: must be a recognised name for the chain — "mainnet" or
 *   the chain's testnet name ("testnet4" / "sepolia" / "nile", the
 *   DerivationPolicy.TESTNETS values, case-insensitive). Anything else
 *   refuses. ETH additionally binds the protobuf chain id to the
 *   network (1 / 11155111); BTC binds the address shapes to the
 *   network (tb1... only on testnet4, never on mainnet). TRX has no
 *   on-chain network marker — a TransferContract is identical on
 *   mainnet and Nile — so for TRX the name is checked for
 *   recognition only, and the network binding rests on the caller
 *   and the transport endpoint, not on the bytes.
 * - assetId: must name the chain's NATIVE asset — the chain id
 *   ("btc" / "eth" / "trx") or the registry's mainnet CAIP asset id
 *   (see NATIVE_ASSET_IDS). Token transfers are refused, not signed
 *   unbound: a token's recipient and amount live in calldata (ERC-20)
 *   or a TriggerSmartContract (TRC-20), where these checks cannot see
 *   them. A future token signer must bind those explicitly.
 * - amount: a strict decimal integer in the asset's smallest unit,
 *   positive, exactly equal to the amount in the protobuf bytes.
 * - feeEstimate / maxFee: strict decimal integers, estimate <= max,
 *   and the most the bytes can spend must fit the max: ETH gas price
 *   (legacy) or maxFeePerGas (enveloped) x gas limit; TRX feeLimit;
 *   BTC the caller plan's fee when a plan is present. (Residual,
 *   documented: the exact BTC fee is byteFee x the signed tx's vsize,
 *   known only after signing; the binding covers the recipient, the
 *   amount, a positive fee rate, and the plan fee ceiling.)
 * - utxoOutpoints (BTC): the "txid:vout" outpoints the input spends
 *   must be exactly the payload's reviewed set, so a different coin
 *   cannot be substituted after review. (Residual, documented: the
 *   binding does not check that each outpoint's locking script pays
 *   the sender — a payload declaring a foreign outpoint still binds
 *   on recipient/amount/outpoints; ownership rests on the caller
 *   supplying the wallet's own UTXOs.)
 * - derivationPath: must match the wallet's fixed policy for the
 *   chain — account 0, receiving branch 0, only the final index
 *   varying (BTC purposes 44/49/84, ETH 44'/60', TRX 44'/195'). Any
 *   other path refuses before any key is fetched.
 * - senderAddress: must equal the address derived from the key at
 *   derivationPath (the engine derives it from the public key and
 *   passes it in). A payload whose sender is not the key's address
 *   refuses. TRX additionally requires the contract's owner to be the
 *   sender.
 * - recipientAddress: must equal the recipient in the protobuf bytes
 *   (exact for BTC, case-insensitive for ETH, normalised 21-byte hex
 *   for TRX).
 * - C-M37 (fix-audit-3): a BTC input carrying a private key refuses
 *   — the engine appends its own key, so a smuggled key would
 *   survive alongside it. The engine also clears the field before
 *   adding its key.
 * - C-M38 (fix-audit-3): an ETH input carrying transfer calldata,
 *   an access list, a user operation, an EIP-7702 authorisation, or
 *   a private key refuses. The engine then signs a signing input
 *   rebuilt from the verified projection (buildEthSigningInput),
 *   never the caller bytes — so no unbound field can reach the
 *   signer.
 *
 * Everything fails closed with EngineError.SigningRefused and a
 * value-free message (no addresses, amounts, or paths in errors).
 */
object PayloadBinding {

    /**
     * The registry's mainnet CAIP asset ids for the native assets
     * (apps/android/app/src/main/assets/registry/chains.json). A
     * FrozenPayload may name the native asset by chain id or by this
     * id; anything else is a token (or unknown) and refuses.
     */
    private val NATIVE_ASSET_IDS: Map<Chain, Set<String>> = mapOf(
        Chain.BTC to setOf(
            "btc",
            "bip122:000000000019d6689c085ae165831e93/slip44:0",
        ),
        Chain.ETH to setOf(
            "eth",
            "eip155:1/slip44:60",
        ),
        Chain.TRX to setOf(
            "trx",
            "tron:0x2b6653dc/slip44:195",
        ),
        Chain.TON to setOf("ton"),
    )

    /** A derivation path that passed the policy check. */
    data class CheckedDerivationPath(
        /** The varying final index (0..2147483647). */
        val index: Int,
        /** BTC only: the key version the path's purpose implies. */
        val btcVersion: BtcKeyVersion?,
    )

    /** The bindable fields of a decoded signing input, per chain. */
    sealed class ParsedSigningInput {
        /** Native BTC transfer: recipient, satoshis, fee rate, optional caller plan, spent outpoints. */
        data class Btc(
            val toAddress: String,
            val amount: Long,
            val byteFee: Long,
            val planAmount: Long?,
            val planFee: Long?,
            val utxoOutpoints: List<String>,
        ) : ParsedSigningInput()

        /**
         * Native ETH transfer: recipient, wei, chain id, most the
         * bytes can spend on gas — plus, C-M38, the exact gas /
         * nonce / mode fields, so the engine can sign a signing
         * input rebuilt from this verified projection instead of
         * the caller bytes. The gas fields are raw bytes, preserved
         * exactly; the nonce is carried verbatim (the payload
         * promises no nonce, and it cannot change the recipient,
         * the amount, or the fee ceiling).
         */
        data class Eth(
            val toAddress: String,
            val amount: BigInteger,
            val chainId: BigInteger,
            val maxGasSpend: BigInteger,
            val txMode: Ethereum.TransactionMode,
            val gasLimit: ByteString,
            val gasPrice: ByteString,
            val maxFeePerGas: ByteString,
            val maxInclusionFeePerGas: ByteString,
            val nonce: ByteString,
        ) : ParsedSigningInput()

        /** Native TRX TransferContract: owner + recipient as 21-byte hex, SUN amount, SUN fee limit. */
        data class Trx(
            val ownerHex: String,
            val toHex: String,
            val amount: Long,
            val feeLimit: Long,
        ) : ParsedSigningInput()
    }

    // ---- Derivation path -------------------------------------------------

    private data class PathComponent(val index: Int, val hardened: Boolean)

    /**
     * Parses a BIP-32 path ("m/44'/60'/0'/0/3") into components, or
     * null when it is not a canonical path: no leading zeros, every
     * index below 2^31, hardened marked with a single trailing tick.
     */
    private fun parseDerivationPath(path: String): List<PathComponent>? {
        if (path == "m") return emptyList()
        if (!path.startsWith("m/")) return null
        val out = mutableListOf<PathComponent>()
        for (part in path.substring(2).split("/")) {
            if (part.isEmpty()) return null
            val hardened = part.endsWith("'")
            val digits = if (hardened) part.dropLast(1) else part
            if (digits.isEmpty() || !digits.all { it.isDigit() }) return null
            if (digits.length > 1 && digits.startsWith("0")) return null
            val value = digits.toLongOrNull() ?: return null
            if (value >= (1L shl 31)) return null
            out += PathComponent(value.toInt(), hardened)
        }
        return out
    }

    /**
     * The wallet's fixed derivation policy for a chain: account 0,
     * receiving branch 0, only the final index varying
     * (DerivationPolicy). Returns the index — and, for BTC, the key
     * version the purpose implies — or a SigningRefused failure for
     * any path outside the policy. TON has no derivation path.
     */
    fun checkDerivationPath(chain: Chain, path: String): Result<CheckedDerivationPath> {
        val parts = parseDerivationPath(path)
            ?: return Result.failure(
                EngineError.SigningRefused("Derivation path is not a valid BIP-32 path"),
            )
        val checked: CheckedDerivationPath? = when (chain) {
            Chain.BTC -> {
                if (parts.size != 5) {
                    null
                } else {
                    val version = when {
                        parts[0] == PathComponent(44, true) -> BtcKeyVersion.XPUB
                        parts[0] == PathComponent(49, true) -> BtcKeyVersion.YPUB
                        parts[0] == PathComponent(84, true) -> BtcKeyVersion.ZPUB
                        else -> null
                    }
                    if (version == null) {
                        null
                    } else if (parts[1] != PathComponent(0, true) ||
                        parts[2] != PathComponent(0, true) ||
                        parts[3] != PathComponent(0, false)
                    ) {
                        null
                    } else if (parts[4].hardened || parts[4].index > DerivationPolicy.MAX_INDEX) {
                        null
                    } else {
                        CheckedDerivationPath(parts[4].index, version)
                    }
                }
            }
            Chain.ETH -> exactTemplate(parts, coin = 60)
            Chain.TRX -> exactTemplate(parts, coin = 195)
            Chain.TON -> null
        }
        return checked?.let { Result.success(it) }
            ?: Result.failure(
                EngineError.SigningRefused(
                    "Derivation path is outside the wallet policy for this chain",
                ),
            )
    }

    /** m/44'/coin'/0'/0/index, nothing else. */
    private fun exactTemplate(parts: List<PathComponent>, coin: Int): CheckedDerivationPath? {
        if (parts.size != 5) return null
        if (parts[0] != PathComponent(44, true)) return null
        if (parts[1] != PathComponent(coin, true)) return null
        if (parts[2] != PathComponent(0, true)) return null
        if (parts[3] != PathComponent(0, false)) return null
        if (parts[4].hardened || parts[4].index > DerivationPolicy.MAX_INDEX) return null
        return CheckedDerivationPath(parts[4].index, null)
    }

    // ---- Network -----------------------------------------------------------

    /** "mainnet" or the chain's testnet name (DerivationPolicy.TESTNETS), case-insensitive. */
    fun recognisedNetwork(chain: Chain, network: String): Boolean {
        val name = network.trim().lowercase()
        return when (chain) {
            Chain.BTC -> name == "mainnet" || name == "testnet4"
            Chain.ETH -> name == "mainnet" || name == "sepolia"
            Chain.TRX -> name == "mainnet" || name == "nile"
            Chain.TON -> false
        }
    }

    /** The EVM chain id a network name means, or null when unrecognised. */
    fun ethChainId(network: String): BigInteger? = when (network.trim().lowercase()) {
        "mainnet" -> BigInteger.ONE
        "sepolia" -> BigInteger.valueOf(11155111)
        else -> null
    }

    /**
     * "mainnet" for checksummed bc1/1/3 addresses, "testnet4" for
     * checksummed tb1/m/n/2, null otherwise. Classification is
     * checksum-validated, not prefix-only: 1E-F51 mapped bare
     * prefixes, so any string starting with m, n or 2 (e.g. "not an
     * address") classified as testnet4 and the payload network guard
     * below treated garbage as a testnet address. Base58 inputs go
     * through Base58Check (25 bytes, valid checksum) and map on the
     * version byte (0x00/0x05 mainnet, 0x6f/0xc4 testnet); bech32
     * inputs go through the BIP-173/350 checksum and map on the hrp
     * (Validation.btcSegwitNetwork — any in-range program, not only
     * the 20/32-byte shapes this wallet derives, since the
     * PayloadBinding fixtures encode 21-byte programs).
     */
    fun btcAddressNetwork(address: String): String? {
        val lower = address.lowercase()
        if (lower.startsWith("bc1") || lower.startsWith("tb1")) {
            return Validation.btcSegwitNetwork(address)
        }
        return when (Validation.btcBase58Version(address)) {
            0x00, 0x05 -> "mainnet"
            0x6f, 0xc4 -> "testnet4"
            else -> null
        }
    }

    // ---- Amounts -----------------------------------------------------------

    /**
     * Strict decimal integer: digits only — no sign, whitespace, or
     * decimal point. Null when malformed. (BigInteger accepts leading
     * zeros; the comparison is numeric, so "010" is 10.)
     */
    fun parseDecimalAmount(value: String): BigInteger? {
        if (value.isEmpty() || !value.all { it.isDigit() }) return null
        return try {
            BigInteger(value)
        } catch (_: NumberFormatException) {
            null
        }
    }

    /** Unsigned big-endian bytes as a BigInteger (empty bytes are 0). */
    private fun unsigned(bytes: com.google.protobuf.ByteString): BigInteger =
        BigInteger(1, bytes.toByteArray())

    /**
     * An OutPoint as "txid:vout", txid in display form: the hash
     * bytes reversed, as block explorers show them. The payload's
     * reviewed outpoints use the same spelling, so the two lists
     * compare directly.
     */
    private fun outpointString(outPoint: Bitcoin.OutPoint): String {
        val hash = outPoint.hash.toByteArray().reversedArray()
        val txid = hash.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return "$txid:${outPoint.index}"
    }

    // ---- TRON addresses ----------------------------------------------------

    /**
     * Normalises a TRON address string from a protobuf contract to the
     * 21-byte hex form (0x41 + 20 bytes). Accepts base58check (T...,
     * checksum-verified via Validation) or 42-char hex; null for
     * anything else. The proto's address form is not pinned by the
     * schema, so both spellings a caller might use are accepted — and
     * both are compared in the same normalised form.
     */
    fun normalizeTronAddress(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.startsWith("T")) {
            if (!Validation.isValidTrx(trimmed)) return null
            val decoded = decodeBase58(trimmed) ?: return null
            if (decoded.size != 25) return null
            return decoded.copyOfRange(0, 21).joinToString("") {
                "%02x".format(it.toInt() and 0xFF)
            }
        }
        if (trimmed.length == 42 && trimmed.startsWith("41") &&
            trimmed.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        ) {
            return trimmed.lowercase()
        }
        return null
    }

    // ---- Parsing -----------------------------------------------------------

    /**
     * Decodes the chain's protobuf signing input into its bindable
     * fields. Refuses undecodable bytes and every input shape that
     * cannot be bound to a native transfer: BTC extra outputs /
     * OP_RETURN / use-max-amount, ETH non-Transfer transactions and
     * non-Legacy/Enveloped modes, TRX non-Transfer contracts.
     */
    fun parseSigningInput(chain: Chain, bytes: ByteArray): Result<ParsedSigningInput> {
        return try {
            when (chain) {
                Chain.BTC -> {
                    val input = Bitcoin.SigningInput.parseFrom(bytes)
                    // Extra outputs or an OP_RETURN carry value the
                    // recipient/amount check cannot see; use-max-amount
                    // makes the amount field meaningless. All refuse.
                    if (input.extraOutputsCount > 0 || input.hasOutputOpReturnIndex()) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Bitcoin input has outputs that cannot be bound",
                            ),
                        )
                    }
                    if (input.useMaxAmount) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Bitcoin max-amount input cannot be bound to a fixed amount",
                            ),
                        )
                    }
                    // C-M37: a private key smuggled in the caller
                    // bytes must never reach the signer. The engine
                    // appends its own key (addPrivateKey), so without
                    // this check a smuggled key survives alongside it
                    // — and the signer would use the caller's key.
                    // The engine also clears the field before adding
                    // its key (defence in depth).
                    if (input.privateKeyCount > 0) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Bitcoin input carries a private key",
                            ),
                        )
                    }
                    val plan = if (input.hasPlan()) input.plan else null
                    Result.success(
                        ParsedSigningInput.Btc(
                            toAddress = input.toAddress,
                            amount = input.amount,
                            byteFee = input.byteFee,
                            planAmount = plan?.amount,
                            planFee = plan?.fee,
                            utxoOutpoints = input.utxoList.mapNotNull {
                                if (it.hasOutPoint()) outpointString(it.outPoint) else null
                            },
                        ),
                    )
                }
                Chain.ETH -> {
                    val input = Ethereum.SigningInput.parseFrom(bytes)
                    if (!input.hasTransaction() || !input.transaction.hasTransfer()) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Only a native ETH transfer can be bound",
                            ),
                        )
                    }
                    // C-M38: fields the binding never read, each of
                    // which changes what the signed transaction
                    // authorises. A native transfer with calldata is
                    // a contract call with value, not a plain
                    // transfer; an access list, a user operation and
                    // an EIP-7702 authorisation all widen the
                    // transaction beyond the reviewed transfer. All
                    // refuse, before any key is used.
                    if (!input.transaction.transfer.data.isEmpty) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Ethereum transfer carries calldata",
                            ),
                        )
                    }
                    if (input.accessListCount > 0) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Ethereum input carries an access list",
                            ),
                        )
                    }
                    if (input.hasUserOperation() || input.hasUserOperationV07()) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Ethereum input carries a user operation",
                            ),
                        )
                    }
                    if (input.hasEip7702Authorization()) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Ethereum input carries an EIP-7702 authorisation",
                            ),
                        )
                    }
                    // Same class, same treatment: a smuggled private
                    // key — the engine replaces it, but it must never
                    // be present in the first place. (There is no
                    // second recipient spelling to refuse:
                    // toAddressBytes is the same string field as
                    // toAddress viewed as bytes, not a separate
                    // field — the binding already compares toAddress.)
                    if (!input.privateKey.isEmpty) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Ethereum input carries a private key",
                            ),
                        )
                    }
                    if (input.gasLimit.isEmpty) {
                        return Result.failure(
                            EngineError.SigningRefused("Ethereum input has no gas limit"),
                        )
                    }
                    val gasLimit = unsigned(input.gasLimit)
                    if (gasLimit == BigInteger.ZERO) {
                        return Result.failure(
                            EngineError.SigningRefused("Ethereum gas limit must be positive"),
                        )
                    }
                    val maxGasSpend = when (input.txMode) {
                        Ethereum.TransactionMode.Legacy -> {
                            if (input.gasPrice.isEmpty) {
                                return Result.failure(
                                    EngineError.SigningRefused(
                                        "Legacy Ethereum input has no gas price",
                                    ),
                                )
                            }
                            unsigned(input.gasPrice) * gasLimit
                        }
                        Ethereum.TransactionMode.Enveloped -> {
                            if (input.maxFeePerGas.isEmpty) {
                                return Result.failure(
                                    EngineError.SigningRefused(
                                        "Enveloped Ethereum input has no max fee per gas",
                                    ),
                                )
                            }
                            unsigned(input.maxFeePerGas) * gasLimit
                        }
                        else -> {
                            return Result.failure(
                                EngineError.SigningRefused(
                                    "Unsupported Ethereum transaction mode",
                                ),
                            )
                        }
                    }
                    Result.success(
                        ParsedSigningInput.Eth(
                            toAddress = input.toAddress,
                            amount = unsigned(input.transaction.transfer.amount),
                            chainId = unsigned(input.chainId),
                            maxGasSpend = maxGasSpend,
                            txMode = input.txMode,
                            gasLimit = input.gasLimit,
                            gasPrice = input.gasPrice,
                            maxFeePerGas = input.maxFeePerGas,
                            maxInclusionFeePerGas = input.maxInclusionFeePerGas,
                            nonce = input.nonce,
                        ),
                    )
                }
                Chain.TRX -> {
                    val input = Tron.SigningInput.parseFrom(bytes)
                    if (!input.hasTransaction()) {
                        return Result.failure(
                            EngineError.SigningRefused("TRON input has no transaction"),
                        )
                    }
                    val tx = input.transaction
                    if (!tx.hasTransfer()) {
                        return Result.failure(
                            EngineError.SigningRefused(
                                "Only a TRX TransferContract can be bound",
                            ),
                        )
                    }
                    val transfer = tx.transfer
                    val ownerHex = normalizeTronAddress(transfer.ownerAddress)
                        ?: return Result.failure(
                            EngineError.SigningRefused(
                                "TRX contract owner address is not recognised",
                            ),
                        )
                    val toHex = normalizeTronAddress(transfer.toAddress)
                        ?: return Result.failure(
                            EngineError.SigningRefused(
                                "TRX contract recipient address is not recognised",
                            ),
                        )
                    Result.success(
                        ParsedSigningInput.Trx(
                            ownerHex = ownerHex,
                            toHex = toHex,
                            amount = transfer.amount,
                            feeLimit = tx.feeLimit,
                        ),
                    )
                }
                Chain.TON -> Result.failure(
                    EngineError.SigningRefused("TON signing is unimplemented in this build"),
                )
            }
        } catch (_: Exception) {
            Result.failure(
                EngineError.SigningRefused("Signing input bytes do not decode"),
            )
        }
    }

    // ---- Rebuilding --------------------------------------------------------

    /** Minimal big-endian bytes for a non-negative BigInteger (no sign byte). */
    private fun unsignedBytes(value: BigInteger): ByteString {
        val bytes = value.toByteArray()
        val stripped =
            if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size)
            else bytes
        return ByteString.copyFrom(stripped)
    }

    /**
     * C-M38: rebuilds an Ethereum signing input from the verified
     * projection — the engine signs THIS, never the caller bytes.
     * Every field the signer can see comes from the projection:
     * recipient, amount, chain id, gas fields, mode, nonce. The
     * refused fields (calldata, access list, user operations,
     * EIP-7702 authorisation, smuggled private key) cannot be
     * present in a rebuilt input because the projection never
     * carried them.
     */
    fun buildEthSigningInput(
        parsed: ParsedSigningInput.Eth,
        privateKey: ByteString,
    ): Ethereum.SigningInput {
        val transfer = Ethereum.Transaction.Transfer.newBuilder()
            .setAmount(unsignedBytes(parsed.amount))
            .build()
        val transaction = Ethereum.Transaction.newBuilder()
            .setTransfer(transfer)
            .build()
        val builder = Ethereum.SigningInput.newBuilder()
            .setChainId(unsignedBytes(parsed.chainId))
            .setNonce(parsed.nonce)
            .setTxMode(parsed.txMode)
            .setGasLimit(parsed.gasLimit)
            .setToAddress(parsed.toAddress)
            .setTransaction(transaction)
            .setPrivateKey(privateKey)
        when (parsed.txMode) {
            Ethereum.TransactionMode.Legacy -> builder.gasPrice = parsed.gasPrice
            Ethereum.TransactionMode.Enveloped -> {
                builder.maxFeePerGas = parsed.maxFeePerGas
                builder.maxInclusionFeePerGas = parsed.maxInclusionFeePerGas
            }
            else -> throw IllegalStateException(
                "Ethereum transaction mode was refused at parse time",
            )
        }
        return builder.build()
    }

    // ---- Verification ------------------------------------------------------

    /**
     * Verifies every promised field of [payload] against the decoded
     * [input] and the sender address the engine derived from the key
     * at derivationPath. Success means the bytes about to be signed
     * are exactly the reviewed intent: same network, same native
     * asset, same recipient, same amount, same sender, fees within
     * the reviewed max. Any mismatch is a SigningRefused failure.
     */
    fun verify(
        payload: FrozenPayload,
        input: ParsedSigningInput,
        senderAddressFromKey: String,
    ): Result<Unit> {
        fun refuse(reason: String): Result<Unit> =
            Result.failure(EngineError.SigningRefused("Payload binding failed: $reason"))

        if (!recognisedNetwork(payload.chain, payload.network)) {
            return refuse("unknown network for this chain")
        }
        val nativeIds = NATIVE_ASSET_IDS[payload.chain].orEmpty()
        if (payload.assetId !in nativeIds) {
            return refuse("only the chain native asset can be signed by this signer")
        }
        val amount = parseDecimalAmount(payload.amount)
            ?: return refuse("amount is not a decimal integer")
        if (amount <= BigInteger.ZERO) {
            return refuse("amount must be positive")
        }
        val feeEstimate = parseDecimalAmount(payload.feeEstimate)
            ?: return refuse("fee estimate is not a decimal integer")
        val maxFee = parseDecimalAmount(payload.maxFee)
            ?: return refuse("max fee is not a decimal integer")
        if (feeEstimate > maxFee) {
            return refuse("fee estimate exceeds the max fee")
        }

        // Sender: the key at derivationPath must actually be the sender.
        // (The engine derives this from the key's public key; ETH
        // compares case-insensitively — EIP-55 vs lowercase spellings;
        // TRX compares normalised 21-byte hex, because the payload
        // may spell the address in base58check or in hex while the
        // key address arrives in base58check.)
        val senderMatches = when (payload.chain) {
            Chain.ETH -> senderAddressFromKey.equals(payload.senderAddress, ignoreCase = true)
            Chain.TRX -> {
                val keyHex = normalizeTronAddress(senderAddressFromKey)
                val payloadHex = normalizeTronAddress(payload.senderAddress)
                keyHex != null && keyHex == payloadHex
            }
            else -> senderAddressFromKey == payload.senderAddress
        }
        if (!senderMatches) {
            return refuse("sender address does not match the derivation path")
        }

        return when (payload.chain) {
            Chain.BTC -> {
                val btc = input as? ParsedSigningInput.Btc
                    ?: return refuse("input is not a Bitcoin input")
                if (btc.toAddress != payload.recipientAddress) {
                    return refuse("recipient does not match the signing input")
                }
                if (amount != BigInteger.valueOf(btc.amount)) {
                    return refuse("amount does not match the signing input")
                }
                // The spent coins must be exactly the reviewed set:
                // a different outpoint in the bytes than in the
                // payload refuses, so no coin can be substituted
                // after review. Order-insensitive — the set matters.
                if (payload.utxoOutpoints.sorted() != btc.utxoOutpoints.sorted()) {
                    return refuse("spent outpoints do not match the reviewed payload")
                }
                if (btc.byteFee <= 0) {
                    return refuse("Bitcoin fee rate must be positive")
                }
                if (btc.planAmount != null && btc.planAmount != btc.amount) {
                    return refuse("plan amount does not match the signing input")
                }
                if (btc.planFee != null) {
                    if (btc.planFee < 0) {
                        return refuse("plan fee must not be negative")
                    }
                    if (BigInteger.valueOf(btc.planFee) > maxFee) {
                        return refuse("plan fee exceeds the max fee")
                    }
                }
                val network = payload.network.trim().lowercase()
                if (btcAddressNetwork(payload.recipientAddress) != network ||
                    btcAddressNetwork(payload.senderAddress) != network
                ) {
                    return refuse("address network does not match the payload network")
                }
                Result.success(Unit)
            }
            Chain.ETH -> {
                val eth = input as? ParsedSigningInput.Eth
                    ?: return refuse("input is not an Ethereum input")
                if (!eth.toAddress.equals(payload.recipientAddress, ignoreCase = true)) {
                    return refuse("recipient does not match the signing input")
                }
                if (amount != eth.amount) {
                    return refuse("amount does not match the signing input")
                }
                val expectedChainId = ethChainId(payload.network)
                    ?: return refuse("unknown network for this chain")
                if (eth.chainId != expectedChainId) {
                    return refuse("chain id does not match the payload network")
                }
                if (eth.maxGasSpend > maxFee) {
                    return refuse("gas spend exceeds the max fee")
                }
                Result.success(Unit)
            }
            Chain.TRX -> {
                val trx = input as? ParsedSigningInput.Trx
                    ?: return refuse("input is not a TRON input")
                val recipientHex = normalizeTronAddress(payload.recipientAddress)
                    ?: return refuse("recipient address is not a valid TRON address")
                if (trx.toHex != recipientHex) {
                    return refuse("recipient does not match the signing input")
                }
                val senderHex = normalizeTronAddress(payload.senderAddress)
                    ?: return refuse("sender address is not a valid TRON address")
                if (trx.ownerHex != senderHex) {
                    return refuse("contract owner is not the sender")
                }
                if (amount != BigInteger.valueOf(trx.amount)) {
                    return refuse("amount does not match the signing input")
                }
                if (trx.feeLimit < 0) {
                    return refuse("fee limit must not be negative")
                }
                if (BigInteger.valueOf(trx.feeLimit) > maxFee) {
                    return refuse("fee limit exceeds the max fee")
                }
                Result.success(Unit)
            }
            Chain.TON -> refuse("TON signing is unimplemented in this build")
        }
    }
}
