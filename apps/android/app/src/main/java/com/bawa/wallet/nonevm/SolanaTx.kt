package com.bawa.wallet.nonevm

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure Solana transaction machinery (G22) — base58, shortvec,
 * legacy message compilation, ed25519 signing and PDA derivation,
 * written locally instead of through WalletCore.
 *
 * Why not WalletCore: B24's transfers use WalletCore's typed
 * builders, but its 4.8.4 proto surface for SPL transfers, stake
 * instructions and externally-built (Jupiter) transactions cannot
 * be verified from this tree — the AAR/proto live only on the
 * build machine. This layer is small, fully specified by the
 * Solana wire format, and every piece is pinned by JVM tests
 * (RFC 8032 vectors for the signer, canonical base58 vectors,
 * hand-checked message bytes). B24's WalletCore paths are
 * untouched and keep working as before.
 */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val BASE = BigInteger.valueOf(58)

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val leadingZeros = bytes.takeWhile { it == 0.toByte() }.size
        var num = BigInteger(1, bytes)
        val out = StringBuilder()
        while (num > BigInteger.ZERO) {
            val (quotient, remainder) = num.divideAndRemainder(BASE)
            out.append(ALPHABET[remainder.toInt()])
            num = quotient
        }
        repeat(leadingZeros) { out.append('1') }
        return out.reverse().toString()
    }

    fun decode(text: String): ByteArray {
        if (text.isEmpty()) return ByteArray(0)
        var num = BigInteger.ZERO
        for (c in text) {
            val digit = ALPHABET.indexOf(c)
            require(digit >= 0) { "invalid base58 character: $c" }
            num = num.multiply(BASE).add(BigInteger.valueOf(digit.toLong()))
        }
        val leadingZeros = text.takeWhile { it == '1' }.length
        val body = if (num == BigInteger.ZERO) {
            ByteArray(0)
        } else {
            val raw = num.toByteArray()
            if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
        }
        return ByteArray(leadingZeros) + body
    }

    /** A Solana public key / hash is exactly 32 bytes when decoded. */
    fun isValidPubkey(text: String): Boolean =
        runCatching { decode(text).size == 32 }.getOrDefault(false)
}

/** Solana's compact-u16 ("shortvec") length prefix. */
object Shortvec {
    fun encode(value: Int): ByteArray {
        require(value >= 0) { "shortvec value must be >= 0" }
        var remaining = value
        val out = mutableListOf<Byte>()
        while (true) {
            var byte = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) byte = byte or 0x80
            out.add(byte.toByte())
            if (remaining == 0) break
        }
        return out.toByteArray()
    }

    /** Returns (value, bytesConsumed). */
    fun decode(bytes: ByteArray, offset: Int = 0): Pair<Int, Int> {
        var value = 0
        var shift = 0
        var consumed = 0
        while (true) {
            require(offset + consumed < bytes.size) { "shortvec overruns buffer" }
            val byte = bytes[offset + consumed].toInt() and 0xff
            value = value or ((byte and 0x7f) shl shift)
            consumed++
            if (byte and 0x80 == 0) break
            shift += 7
            require(shift < 28) { "shortvec too long" }
        }
        return value to consumed
    }
}

/**
 * Ed25519 over BouncyCastle (deterministic, RFC 8032): the seed is
 * the 32-byte private key WalletCore hands back for the Phantom
 * path — the same bytes NonEvmSigner passes to WalletCore today.
 */
object SolanaKeys {
    fun publicKey(seed: ByteArray): ByteArray {
        require(seed.size == 32) { "ed25519 seed must be 32 bytes" }
        return Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded
    }

    fun sign(seed: ByteArray, message: ByteArray): ByteArray {
        require(seed.size == 32) { "ed25519 seed must be 32 bytes" }
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(seed, 0))
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
        runCatching {
            val verifier = Ed25519Signer()
            verifier.init(false, org.bouncycastle.crypto.params.Ed25519PublicKeyParameters(publicKey, 0))
            verifier.update(message, 0, message.size)
            verifier.verifySignature(signature)
        }.getOrDefault(false)
}

/**
 * Program-derived addresses: sha256(seeds ‖ bump ‖ programId ‖
 * "ProgramDerivedAddress"), valid only when the result is NOT a
 * point on the ed25519 curve.
 */
object ProgramAddress {
    private val MARKER = "ProgramDerivedAddress".toByteArray(Charsets.US_ASCII)
    private val P: BigInteger = BigInteger.valueOf(2L).pow(255).subtract(BigInteger.valueOf(19))
    // ed25519 d = -121665/121666 (mod p) — the standard constant.
    private val D: BigInteger =
        BigInteger("37095705934669439343138083508754565189542113879843219016388785533085940283555")

    /** True when [bytes] decompress to a valid ed25519 point. */
    fun isOnCurve(bytes: ByteArray): Boolean {
        if (bytes.size != 32) return false
        val signBit = (bytes[31].toInt() and 0x80) != 0
        val yBytes = bytes.copyOf()
        yBytes[31] = (yBytes[31].toInt() and 0x7f).toByte()
        val y = littleEndianToBigInteger(yBytes)
        if (y >= P) return false
        // x² = (y² − 1) / (d·y² + 1)  (mod p)
        val y2 = y.multiply(y).mod(P)
        val numerator = y2.subtract(BigInteger.ONE).mod(P)
        val denominator = D.multiply(y2).add(BigInteger.ONE).mod(P)
        if (denominator == BigInteger.ZERO) return false
        val xx = numerator.multiply(denominator.modInverse(P)).mod(P)
        if (xx == BigInteger.ZERO) return !signBit
        // Legendre symbol: xx is a quadratic residue iff xx^((p−1)/2) == 1.
        return xx.modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(2L)), P) == BigInteger.ONE
    }

    fun createProgramAddress(seeds: List<ByteArray>, bump: Int, programId: ByteArray): ByteArray {
        require(programId.size == 32) { "program id must be 32 bytes" }
        require(bump in 0..255) { "bump out of range" }
        val digest = MessageDigest.getInstance("SHA-256")
        for (seed in seeds) {
            require(seed.size <= 32) { "PDA seed longer than 32 bytes" }
            digest.update(seed)
        }
        digest.update(byteArrayOf(bump.toByte()))
        digest.update(programId)
        digest.update(MARKER)
        return digest.digest()
    }

    /** The canonical (first valid, searching bump 255 down) PDA. */
    fun findProgramAddress(seeds: List<ByteArray>, programId: ByteArray): Pair<ByteArray, Int> {
        for (bump in 255 downTo 0) {
            val candidate = createProgramAddress(seeds, bump, programId)
            if (!isOnCurve(candidate)) return candidate to bump
        }
        throw IllegalStateException("No viable program address bump seed.")
    }

    private fun littleEndianToBigInteger(bytes: ByteArray): BigInteger {
        val reversed = bytes.reversedArray()
        return BigInteger(1, reversed)
    }
}

/** One account's role in an instruction. [pubkey] is 32 raw bytes. */
data class AccountMeta(val pubkey: ByteArray, val isSigner: Boolean, val isWritable: Boolean) {
    override fun equals(other: Any?): Boolean =
        other is AccountMeta && pubkey.contentEquals(other.pubkey) &&
            isSigner == other.isSigner && isWritable == other.isWritable

    override fun hashCode(): Int = pubkey.contentHashCode() * 31 + isSigner.hashCode() * 2 + isWritable.hashCode()
}

data class SolanaInstruction(
    val programId: ByteArray,
    val accounts: List<AccountMeta>,
    val data: ByteArray,
)

/**
 * Legacy message compilation + transaction assembly. Key ordering
 * follows the protocol: fee payer first, then writable signers,
 * read-only signers, writable non-signers, read-only non-signers —
 * first-seen order preserved inside each class, privileges merged
 * by OR across instructions.
 */
object SolanaMessageCompiler {

    data class CompiledMessage(
        val bytes: ByteArray,
        /** All account keys in message order; the first [signerCount] sign. */
        val accountKeys: List<ByteArray>,
        val signerCount: Int,
    )

    fun compile(
        feePayer: ByteArray,
        instructions: List<SolanaInstruction>,
        recentBlockhash: ByteArray,
    ): CompiledMessage {
        require(feePayer.size == 32 && recentBlockhash.size == 32) { "keys and blockhash are 32 bytes" }
        // Merge privileges; fee payer is always a writable signer.
        val merged = LinkedHashMap<String, AccountMeta>()
        fun add(meta: AccountMeta) {
            val key = Base58.encode(meta.pubkey)
            val existing = merged[key]
            merged[key] = if (existing == null) {
                meta
            } else {
                AccountMeta(
                    meta.pubkey,
                    existing.isSigner || meta.isSigner,
                    existing.isWritable || meta.isWritable,
                )
            }
        }
        add(AccountMeta(feePayer, isSigner = true, isWritable = true))
        for (instruction in instructions) {
            for (meta in instruction.accounts) add(meta)
            add(AccountMeta(instruction.programId, isSigner = false, isWritable = false))
        }
        val payerKey = Base58.encode(feePayer)
        val all = merged.values.toList()
        val writableSigners = all.filter { it.isSigner && it.isWritable }
            .sortedBy { if (Base58.encode(it.pubkey) == payerKey) 0 else 1 }
        val readonlySigners = all.filter { it.isSigner && !it.isWritable }
        val writableNonSigners = all.filter { !it.isSigner && it.isWritable }
        val readonlyNonSigners = all.filter { !it.isSigner && !it.isWritable }
        val ordered = writableSigners + readonlySigners + writableNonSigners + readonlyNonSigners
        val keys = ordered.map { it.pubkey }
        val indexOf = HashMap<String, Int>()
        keys.forEachIndexed { index, key -> indexOf[Base58.encode(key)] = index }

        val out = mutableListOf<Byte>()
        fun push(bytes: ByteArray) = bytes.forEach { out.add(it) }
        // Header.
        out.add((writableSigners.size + readonlySigners.size).toByte())
        out.add(readonlySigners.size.toByte())
        out.add(readonlyNonSigners.size.toByte())
        push(Shortvec.encode(keys.size))
        keys.forEach { push(it) }
        push(recentBlockhash)
        push(Shortvec.encode(instructions.size))
        for (instruction in instructions) {
            out.add(indexOf.getValue(Base58.encode(instruction.programId)).toByte())
            push(Shortvec.encode(instruction.accounts.size))
            for (meta in instruction.accounts) {
                out.add(indexOf.getValue(Base58.encode(meta.pubkey)).toByte())
            }
            push(Shortvec.encode(instruction.data.size))
            push(instruction.data)
        }
        return CompiledMessage(
            bytes = out.toByteArray(),
            accountKeys = keys,
            signerCount = writableSigners.size + readonlySigners.size,
        )
    }

    /**
     * Assembles a signed legacy transaction. [seedsByPubkey] maps
     * base58 pubkey → 32-byte ed25519 seed for every signer we can
     * sign for; the fee payer's signature is mandatory, any other
     * missing signer is an error (a partially-signed transaction
     * is never returned).
     */
    fun signTransaction(compiled: CompiledMessage, seedsByPubkey: Map<String, ByteArray>): ByteArray {
        val signatures = Array(compiled.signerCount) { ByteArray(64) }
        for (i in 0 until compiled.signerCount) {
            val key = Base58.encode(compiled.accountKeys[i])
            val seed = seedsByPubkey[key]
                ?: throw IllegalStateException("No key available for required signer $key")
            signatures[i] = SolanaKeys.sign(seed, compiled.bytes)
        }
        val out = mutableListOf<Byte>()
        out.addAll(Shortvec.encode(signatures.size).toList())
        signatures.forEach { sig -> sig.forEach { out.add(it) } }
        compiled.bytes.forEach { out.add(it) }
        return out.toByteArray()
    }
}

/**
 * Signing for transactions built by someone else (G24: Jupiter's
 * swap transactions). The message bytes are signed as-is — we
 * never recompile an external transaction — and our signature is
 * placed at the index our pubkey occupies among the message's
 * static signer keys. Works for legacy and v0 messages.
 */
object ExternalTransactionSigner {

    data class ParsedTransaction(
        val signatureCount: Int,
        /** Offset where the message begins (= end of the signature block). */
        val messageOffset: Int,
        /** The static account keys, in message order. */
        val staticKeys: List<ByteArray>,
        val requiredSignatures: Int,
        val isVersioned: Boolean,
    )

    fun parse(transaction: ByteArray): ParsedTransaction {
        val (sigCount, sigLen) = Shortvec.decode(transaction, 0)
        val messageOffset = sigLen + sigCount * 64
        require(messageOffset < transaction.size) { "transaction has no message" }
        var cursor = messageOffset
        var versioned = false
        if (transaction[cursor].toInt() and 0x80 != 0) {
            require(transaction[cursor].toInt() and 0x7f == 0) { "unsupported transaction version" }
            versioned = true
            cursor++
        }
        require(cursor + 3 <= transaction.size) { "message header truncated" }
        val required = transaction[cursor].toInt() and 0xff
        cursor += 3
        val (keyCount, keyLen) = Shortvec.decode(transaction, cursor)
        cursor += keyLen
        val keys = ArrayList<ByteArray>(keyCount)
        repeat(keyCount) {
            require(cursor + 32 <= transaction.size) { "account keys truncated" }
            keys.add(transaction.copyOfRange(cursor, cursor + 32))
            cursor += 32
        }
        return ParsedTransaction(sigCount, messageOffset, keys, required, versioned)
    }


    /** One decoded instruction of an external transaction. */
    data class DecodedInstruction(
        val programId: ByteArray,
        val accountIndexes: List<Int>,
        val data: ByteArray,
    )

    /**
     * AR01/B21 decode-before-sign: parse every instruction of
     * a legacy or v0 message. Program ids must be static keys
     * (a program reached through a lookup table cannot be
     * identified here and is refused by the guard below);
     * account indexes may point into lookup tables.
     */
    fun decodeInstructions(transaction: ByteArray): List<DecodedInstruction> {
        val parsed = parse(transaction)
        var cursor = parsed.messageOffset
        if (parsed.isVersioned) cursor++
        cursor += 3 // header
        val (keyCount, keyLen) = Shortvec.decode(transaction, cursor)
        cursor += keyLen + keyCount * 32 + 32 // keys + blockhash
        val (ixCount, ixLen) = Shortvec.decode(transaction, cursor)
        cursor += ixLen
        require(ixCount in 1..64) { "external transaction instruction count out of range" }
        val instructions = ArrayList<DecodedInstruction>(ixCount)
        repeat(ixCount) {
            require(cursor < transaction.size) { "instruction truncated" }
            val programIndex = transaction[cursor].toInt() and 0xff
            cursor++
            require(programIndex < parsed.staticKeys.size) {
                "instruction program is not a static key"
            }
            val (accountCount, accountLen) = Shortvec.decode(transaction, cursor)
            cursor += accountLen
            require(accountCount <= 64 && cursor + accountCount <= transaction.size) {
                "instruction accounts truncated"
            }
            val accounts = (0 until accountCount).map {
                transaction[cursor + it].toInt() and 0xff
            }
            cursor += accountCount
            val (dataLen, dataLenBytes) = Shortvec.decode(transaction, cursor)
            cursor += dataLenBytes
            require(dataLen <= 1232 && cursor + dataLen <= transaction.size) {
                "instruction data truncated"
            }
            instructions += DecodedInstruction(
                programId = parsed.staticKeys[programIndex],
                accountIndexes = accounts,
                data = transaction.copyOfRange(cursor, cursor + dataLen),
            )
            cursor += dataLen
        }
        if (parsed.isVersioned) {
            // Address table lookups must at least parse cleanly.
            val (lookupCount, lookupLen) = Shortvec.decode(transaction, cursor)
            cursor += lookupLen
            require(lookupCount <= 64) { "lookup table count out of range" }
            repeat(lookupCount) {
                require(cursor + 32 <= transaction.size) { "lookup table truncated" }
                cursor += 32
                repeat(2) {
                    val (count, len) = Shortvec.decode(transaction, cursor)
                    cursor += len + count
                    require(cursor <= transaction.size) { "lookup indexes truncated" }
                }
            }
        }
        require(cursor == transaction.size) { "external transaction has trailing bytes" }
        return instructions
    }

    private fun u32Le(data: ByteArray, offset: Int): Long {
        require(offset + 4 <= data.size) { "instruction data too short" }
        var value = 0L
        for (i in 0 until 4) value = value or ((data[offset + i].toLong() and 0xff) shl (8 * i))
        return value
    }

    private fun u64Le(data: ByteArray, offset: Int): java.math.BigInteger {
        require(offset + 8 <= data.size) { "instruction data too short" }
        var value = java.math.BigInteger.ZERO
        for (i in 7 downTo 0) {
            value = value.shiftLeft(8)
                .add(java.math.BigInteger.valueOf(data[offset + i].toLong() and 0xff))
        }
        return value
    }

    /**
     * AR01/B21: refuse an external (provider-built) Solana
     * transaction that is not shaped like the reviewed swap:
     * foreign fee payer, durable-nonce/Assign/SetAuthority/
     * Approve/Burn/Mint/Freeze instructions, a CloseAccount
     * paying anyone but the owner, native/token outflows
     * above the reviewed bounds, or a prioritisation fee
     * above the cap. DEX program instructions themselves are
     * not allowlisted (venues vary per route); simulation
     * before signing is the other half of this guard, wired
     * at the Jupiter call site.
     */
    fun assertSafeToSign(
        transaction: ByteArray,
        ownerPubkey: ByteArray,
        maxNativeOutLamports: java.math.BigInteger,
        maxTokenOutRaw: java.math.BigInteger,
        maxPrioritizationFeeLamports: Long = 1_000_000L,
        // AR01 wave 2: when the reviewed quote names its
        // input mint, a TransferChecked moving any other
        // mint refuses — the outflow bound alone would let
        // a different token leave up to the same raw amount.
        expectedInputMint: ByteArray? = null,
    ) {
        val parsed = parse(transaction)
        require(parsed.staticKeys.isNotEmpty() &&
            parsed.staticKeys[0].contentEquals(ownerPubkey)) {
            "external transaction fee payer is not this account"
        }
        val ownerIndex = parsed.staticKeys.indexOfFirst { it.contentEquals(ownerPubkey) }
        require(ownerIndex >= 0 && ownerIndex < parsed.requiredSignatures) {
            "our key is not a required signer of this transaction"
        }
        fun accountIsOwner(index: Int): Boolean =
            index < parsed.staticKeys.size &&
                parsed.staticKeys[index].contentEquals(ownerPubkey)
        var nativeOut = java.math.BigInteger.ZERO
        var tokenOut = java.math.BigInteger.ZERO
        var computeUnitLimit: Long? = null
        var computeUnitPrice: java.math.BigInteger? = null
        for (ix in decodeInstructions(transaction)) {
            when {
                ix.programId.contentEquals(SolanaPrograms.SYSTEM) -> {
                    // Only Transfer (2) is swap-shaped. Assign,
                    // AdvanceNonceAccount (durable nonce),
                    // AuthorizeNonceAccount, Allocate and the
                    // seed variants all refuse.
                    require(u32Le(ix.data, 0) == 2L) {
                        "external transaction carries a non-transfer system instruction"
                    }
                    if (ix.accountIndexes.isNotEmpty() &&
                        accountIsOwner(ix.accountIndexes[0])
                    ) {
                        nativeOut += u64Le(ix.data, 4)
                    }
                }
                ix.programId.contentEquals(SolanaPrograms.TOKEN) ||
                    ix.programId.contentEquals(SolanaPrograms.TOKEN_2022) -> {
                    require(ix.data.isNotEmpty()) { "token instruction has no discriminator" }
                    when (ix.data[0].toInt() and 0xff) {
                        3, 12 -> { // Transfer / TransferChecked
                            val authorityIndex = if (ix.data[0].toInt() == 3) 2 else 3
                            if (ix.data[0].toInt() == 12 &&
                                expectedInputMint != null
                            ) {
                                // Accounts: source, mint,
                                // destination, authority.
                                require(
                                    ix.accountIndexes.size > 1 &&
                                        ix.accountIndexes[1] <
                                        parsed.staticKeys.size &&
                                        parsed.staticKeys[ix.accountIndexes[1]]
                                            .contentEquals(expectedInputMint),
                                ) {
                                    "external transaction moves a token other than the reviewed input"
                                }
                            }
                            if (ix.accountIndexes.size > authorityIndex &&
                                accountIsOwner(ix.accountIndexes[authorityIndex])
                            ) {
                                tokenOut += u64Le(ix.data, 1)
                            }
                        }
                        9 -> { // CloseAccount: wSOL unwrap shape only
                            require(
                                ix.accountIndexes.size >= 3 &&
                                    accountIsOwner(ix.accountIndexes[1]) &&
                                    accountIsOwner(ix.accountIndexes[2]),
                            ) { "external transaction closes an account to a stranger" }
                        }
                        17 -> Unit // SyncNative (wrap SOL)
                        else -> throw IllegalArgumentException(
                            "external transaction carries a refused token instruction",
                        )
                    }
                }
                ix.programId.contentEquals(SolanaPrograms.STAKE) ->
                    throw IllegalArgumentException(
                        "external transaction carries a stake instruction",
                    )
                // AR01/B21 wave 2: vote and program-loader
                // instructions are never swap-shaped.
                Base58.encode(ix.programId) in REFUSED_PROGRAMS ->
                    throw IllegalArgumentException(
                        "external transaction carries a refused program instruction",
                    )
                ix.programId.contentEquals(SolanaPrograms.ASSOCIATED_TOKEN) -> {
                    // Create-associated-token-account accounts:
                    // payer, account, owner, mint, system,
                    // token program. Creating (and funding
                    // rent for) a stranger's token account
                    // from our fee payer refuses; our own
                    // output account is the swap shape.
                    require(
                        ix.accountIndexes.size >= 3 &&
                            accountIsOwner(ix.accountIndexes[2]),
                    ) {
                        "external transaction creates a token account for a stranger"
                    }
                }
                Base58.encode(ix.programId) == COMPUTE_BUDGET_PROGRAM -> {
                    require(ix.data.isNotEmpty()) { "compute budget instruction is empty" }
                    when (ix.data[0].toInt() and 0xff) {
                        2 -> {
                            // Wave 2: a second limit/price
                            // instruction makes the fee the
                            // runtime charges ambiguous to
                            // this guard; refuse the shape.
                            require(computeUnitLimit == null) {
                                "external transaction repeats the compute-unit limit"
                            }
                            computeUnitLimit = u32Le(ix.data, 1)
                        }
                        3 -> {
                            require(computeUnitPrice == null) {
                                "external transaction repeats the compute-unit price"
                            }
                            computeUnitPrice = u64Le(ix.data, 1)
                        }
                        else -> Unit
                    }
                }
                else -> Unit // DEX/venue program: simulation-bound
            }
        }
        require(nativeOut <= maxNativeOutLamports) {
            "external transaction native outflow exceeds the reviewed amount"
        }
        require(tokenOut <= maxTokenOutRaw) {
            "external transaction token outflow exceeds the reviewed amount"
        }
        val price = computeUnitPrice
        if (price != null) {
            val limit = computeUnitLimit ?: 200_000L
            val feeLamports = price
                .multiply(java.math.BigInteger.valueOf(limit))
                .divide(java.math.BigInteger.valueOf(1_000_000L))
            require(feeLamports <= java.math.BigInteger.valueOf(maxPrioritizationFeeLamports)) {
                "external transaction prioritisation fee exceeds the cap"
            }
        }
    }

    private const val COMPUTE_BUDGET_PROGRAM =
        "ComputeBudget111111111111111111111111111111"

    /** Vote + BPF loader programs: never part of a swap. */
    private val REFUSED_PROGRAMS = setOf(
        "Vote111111111111111111111111111111111111111",
        "BPFLoader2111111111111111111111111111111111",
        "BPFLoaderUpgradeab1e11111111111111111111111",
        "Loader1111111111111111111111111111111111111",
    )

    /**
     * Returns the transaction with our signature inserted. Refuses
     * when our pubkey is not a required signer of the message, or
     * when the signature block is shorter than the required count.
     */
    fun sign(transaction: ByteArray, seed: ByteArray): ByteArray {
        val parsed = parse(transaction)
        require(parsed.signatureCount >= parsed.requiredSignatures) {
            "signature block shorter than the message's required signers"
        }
        val pubkey = SolanaKeys.publicKey(seed)
        val index = parsed.staticKeys.indexOfFirst { it.contentEquals(pubkey) }
        require(index >= 0 && index < parsed.requiredSignatures) {
            "our key is not a required signer of this transaction"
        }
        val message = transaction.copyOfRange(parsed.messageOffset, transaction.size)
        val signature = SolanaKeys.sign(seed, message)
        val out = transaction.copyOf()
        val sigOffset = Shortvec.decode(transaction, 0).second + index * 64
        System.arraycopy(signature, 0, out, sigOffset, 64)
        return out
    }
}

/** Well-known Solana program ids (raw 32-byte form via base58). */
object SolanaPrograms {
    val SYSTEM: ByteArray = Base58.decode("11111111111111111111111111111111")
    val TOKEN: ByteArray = Base58.decode("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA")
    val TOKEN_2022: ByteArray = Base58.decode("TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb")
    val ASSOCIATED_TOKEN: ByteArray = Base58.decode("ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL")
    val STAKE: ByteArray = Base58.decode("Stake11111111111111111111111111111111111111")
    val SYSVAR_CLOCK: ByteArray = Base58.decode("SysvarC1ock11111111111111111111111111111111")
    val SYSVAR_RENT: ByteArray = Base58.decode("SysvarRent111111111111111111111111111111111")
    val SYSVAR_STAKE_HISTORY: ByteArray = Base58.decode("SysvarStakeHistory1111111111111111111111111")
    const val TOKEN_B58 = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022_B58 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val STAKE_B58 = "Stake11111111111111111111111111111111111111"
}

/** Little-endian writers shared by the instruction builders. */
object LeWriter {
    fun u32(value: Long): ByteArray = ByteArray(4) { i -> (value ushr (8 * i)).toByte() }
    fun u64(value: Long): ByteArray = ByteArray(8) { i -> (value ushr (8 * i)).toByte() }
    fun i64(value: Long): ByteArray = u64(value)
    // AUD-060: LeWriter.u128 was deleted — it had no caller
    // anywhere (main or test) and was wrong besides: it
    // silently truncated values wider than 16 bytes and did
    // not sign-extend negatives. Nothing encodes u128 today;
    // if a future instruction needs one, it gets a checked
    // writer and its own tests.
}
