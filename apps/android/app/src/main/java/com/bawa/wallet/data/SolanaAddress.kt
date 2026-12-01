package com.bawa.wallet.data

import java.math.BigInteger
import java.security.MessageDigest

// Solana program-derived addresses (PDAs) — pure math, no RPC. A port
// of the web's derivation in apps/web/src/wallet/adapters/
// token-balances.ts (deriveAssociatedTokenAddress / findProgramAddress
// / isOffEd25519Curve), verified against the same oracle vectors the
// web verified against @solana/spl-token (see SolanaAddressTest):
// OWNER_A + USDC -> BGDSeeSBbHKvgtUiz1oqv3rJtDJvTwc8ToDqiRiSJpYj,
// OWNER_B + USDC -> 6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br,
// OWNER_A + USDC + Token-2022 -> EaM8iM6b7pRm7BUkmHWy3EB4WnKhhnRnwdJfecNjciYi,
// BONK metadata PDA -> FDZZbyY9XGpL3CNKUZxLk3wFTTQYL3TkDiDzqxrizcPN.
// Used by the SPL token balance read (LiveBalanceRepository reads the
// ATA with getAccountInfo): getTokenAccountsByOwner is refused by
// PublicNode (-32602, indexed requests need a personal token, probed
// live 2026-11-24), so the ATA is derived here and read directly.

/** SPL Token Program id (the program that owns classic token accounts). */
const val SOL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"

/** SPL Token-2022 program id. */
const val SOL_TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"

/** Associated Token Program id (the program that owns ATAs). */
const val SOL_ASSOCIATED_TOKEN_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"

/** Metaplex Token Metadata program id. */
const val SOL_METAPLEX_METADATA_PROGRAM_ID = "metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s"

/** Ed25519 field prime p = 2^255 - 19. */
private val ED25519_P: BigInteger =
    BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))

/** Ed25519 curve constant d = -121665/121666 mod p. */
private val ED25519_D: BigInteger =
    ED25519_P.subtract(BigInteger.valueOf(121665))
        .multiply(BigInteger.valueOf(121666).modInverse(ED25519_P))
        .mod(ED25519_P)

private const val BASE58_ALPHABET =
    "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

/** Base58-decoded bytes, or null for an invalid input. */
internal fun decodeBase58(input: String): ByteArray? {
    if (input.isEmpty() || input.any { it !in BASE58_ALPHABET }) return null
    var value = BigInteger.ZERO
    for (ch in input) {
        value = value.multiply(BigInteger.valueOf(58))
            .add(BigInteger.valueOf(BASE58_ALPHABET.indexOf(ch).toLong()))
    }
    val magnitude = if (value == BigInteger.ZERO) {
        ByteArray(0)
    } else {
        val raw = value.toByteArray()
        // BigInteger.toByteArray() prepends a 0x00 sign byte when the
        // top bit is set; it is not part of the value.
        if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }
    val leadingOnes = input.takeWhile { it == '1' }.length
    return ByteArray(leadingOnes) + magnitude
}

/** Base58-encoded bytes (leading zero bytes become '1's). */
internal fun encodeBase58(bytes: ByteArray): String {
    val leadingZeros = bytes.takeWhile { it == 0.toByte() }.count()
    var value = BigInteger(1, bytes)
    val chars = StringBuilder()
    while (value > BigInteger.ZERO) {
        val (quotient, remainder) = value.divideAndRemainder(BigInteger.valueOf(58))
        chars.append(BASE58_ALPHABET[remainder.toInt()])
        value = quotient
    }
    repeat(leadingZeros) { chars.append('1') }
    return chars.reverse().toString()
}

/**
 * True when the 32-byte candidate is NOT a valid ed25519 curve point
 * — the program-derived-address test (Solana's find_program_address:
 * the first bump whose hash is off the curve wins). y is the
 * little-endian 255-bit value (the top bit is the x-sign and plays no
 * part); x^2 = (y^2-1)/(d*y^2+1) has a solution exactly when that
 * quotient is a quadratic residue (Euler's criterion).
 */
internal fun isOffEd25519Curve(candidate: ByteArray): Boolean {
    if (candidate.size != 32) return false
    var y = BigInteger.ZERO
    for (i in 31 downTo 0) {
        y = y.shiftLeft(8)
            .or(BigInteger.valueOf((candidate[i].toInt() and 0xFF).toLong()))
    }
    y = y.and(BigInteger.ONE.shiftLeft(255).subtract(BigInteger.ONE))
    // y >= p is not a valid field element at all — no curve point, so
    // the candidate is off the curve by definition.
    if (y >= ED25519_P) return true
    val y2 = y.multiply(y).mod(ED25519_P)
    val u = y2.subtract(BigInteger.ONE).mod(ED25519_P)
    val v = ED25519_D.multiply(y2).add(BigInteger.ONE).mod(ED25519_P)
    if (u == BigInteger.ZERO) return false // x = 0: on the curve.
    // The web's modInverse(0) is 0 (its modPow), so the Legendre
    // symbol is 0 here, not p - 1: on the curve by the same rule.
    if (v == BigInteger.ZERO) return false
    val legendre = u.multiply(v.modInverse(ED25519_P)).mod(ED25519_P)
        .modPow(
            ED25519_P.subtract(BigInteger.ONE).divide(BigInteger.TWO),
            ED25519_P
        )
    return legendre == ED25519_P.subtract(BigInteger.ONE)
}

/**
 * Solana program-derived address (find_program_address): the first
 * bump, 255 down to 0, whose sha256(seeds + bump + program +
 * "ProgramDerivedAddress") is off the ed25519 curve wins. Pure math,
 * no RPC — shared by the ATA and the Metaplex metadata derivations.
 */
fun findProgramAddress(seeds: List<ByteArray>, programId: String): String? {
    val program = decodeBase58(programId) ?: return null
    if (program.size != 32) return null
    val suffix = "ProgramDerivedAddress".toByteArray(Charsets.UTF_8)
    val digest = MessageDigest.getInstance("SHA-256")
    for (bump in 255 downTo 0) {
        digest.reset()
        for (seed in seeds) digest.update(seed)
        digest.update(bump.toByte())
        digest.update(program)
        digest.update(suffix)
        val hash = digest.digest()
        if (isOffEd25519Curve(hash)) return encodeBase58(hash)
    }
    return null
}

/**
 * Derive an associated token account (ATA) address — pure PDA math,
 * no RPC. Seeds are [owner, token program, mint], the program is the
 * Associated Token Program, and the bump runs 255 down to 0
 * (spl-associated-token-account's find_program_address). Returns null
 * on a malformed address.
 */
fun deriveAssociatedTokenAddress(
    ownerAddress: String,
    mintAddress: String,
    tokenProgramId: String = SOL_TOKEN_PROGRAM_ID
): String? {
    val owner = decodeBase58(ownerAddress) ?: return null
    val mint = decodeBase58(mintAddress) ?: return null
    val program = decodeBase58(tokenProgramId) ?: return null
    if (owner.size != 32 || mint.size != 32 || program.size != 32) return null
    return findProgramAddress(
        listOf(owner, program, mint),
        SOL_ASSOCIATED_TOKEN_PROGRAM_ID
    )
}

/**
 * Derive a mint's Metaplex metadata account — pure PDA math, no RPC.
 * Seeds are ["metadata", metadata program, mint], the program is the
 * Metaplex Token Metadata program. Returns null on a malformed mint.
 */
fun deriveMetaplexMetadataAddress(mintAddress: String): String? {
    val mint = decodeBase58(mintAddress) ?: return null
    val program = decodeBase58(SOL_METAPLEX_METADATA_PROGRAM_ID) ?: return null
    if (mint.size != 32 || program.size != 32) return null
    return findProgramAddress(
        listOf("metadata".toByteArray(Charsets.UTF_8), program, mint),
        SOL_METAPLEX_METADATA_PROGRAM_ID
    )
}
