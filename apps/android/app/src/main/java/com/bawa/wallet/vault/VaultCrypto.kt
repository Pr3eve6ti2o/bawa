package com.bawa.wallet.vault

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM envelope crypto for the vault (unit-testable without Android).
 *
 * Design (from SPEC.md, hardened against bawa audit findings):
 * - A random 32-byte Data Key (DK) encrypts the seed payload with AES-256-GCM.
 * - The DK itself is wrapped two ways, either can unwrap it:
 *   1. Password wrap: Argon2id (vault v3, CMP-16) -> AES-256-GCM.
 *      PBKDF2-HMAC-SHA256 (>= 600k) remains the READ path for
 *      v1/v2 records until their transparent migration on unlock.
 *   2. Device wrap: an Android Keystore key (see AndroidKeystoreProvider) -> AES-256-GCM,
 *      used behind BiometricPrompt on device.
 * - Every GCM operation uses a fresh random 12-byte IV. AAD binds each blob to
 *   its purpose string so blobs cannot be swapped between slots.
 * - All key material lives in ByteArrays that callers must wipe (see Vault).
 */
object VaultCrypto {
    const val PBKDF2_ITERATIONS = 600_000

    /**
     * VLT-01: the largest iteration count a STORED record may claim.
     * Ten times the app's own write value ([PBKDF2_ITERATIONS]) —
     * generous headroom for a future write-value bump, but a tampered
     * record can no longer make unlock derive for minutes/hours
     * (a stored Int.MAX_VALUE was previously honoured literally).
     * This bounds records READ from disk; it never changes the
     * parameters a real password is derived with at write time.
     */
    const val MAX_PBKDF2_ITERATIONS = PBKDF2_ITERATIONS * 10

    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val SALT_BYTES = 16
    private const val DK_BYTES = 32

    // CMP-16: Argon2id write parameters (RFC 9106 / OWASP
    // mobile profile): 19 MiB, t=2, p=1 (OWASP first-choice profile). Memory-hardness is
    // the point PBKDF2 cannot provide; p=1 keeps the pure-Java
    // Bouncy Castle implementation (already a vetted, pinned
    // dependency — bcprov 1.79, no new native code) from
    // contending with the UI thread pool on low-end phones.
    const val ARGON2_MEMORY_KIB = 19_456
    const val ARGON2_ITERATIONS = 2
    const val ARGON2_PARALLELISM = 1

    // Stored-record bounds (the VLT-01 discipline, Argon2id
    // form): a tampered record must not make unlock allocate
    // gigabytes or derive for minutes. The product cap bounds
    // total work (memory x passes) even when each field is
    // individually in range.
    const val MIN_ARGON2_MEMORY_KIB = 8_192
    const val MAX_ARGON2_MEMORY_KIB = 131_072
    const val MAX_ARGON2_ITERATIONS = 6
    const val MAX_ARGON2_PARALLELISM = 4
    const val MAX_ARGON2_WORK_KIB_PASSES = 786_432 // 128 MiB x 6
    const val MIN_ARGON2_SALT_BYTES = 16

    data class Argon2Params(
        val memoryKiB: Int = ARGON2_MEMORY_KIB,
        val iterations: Int = ARGON2_ITERATIONS,
        val parallelism: Int = ARGON2_PARALLELISM,
    )

    /** Are [params] values a stored v3 record may legitimately claim? */
    fun isValidArgon2Params(params: Argon2Params): Boolean =
        params.memoryKiB in MIN_ARGON2_MEMORY_KIB..MAX_ARGON2_MEMORY_KIB &&
            params.iterations in 1..MAX_ARGON2_ITERATIONS &&
            params.parallelism in 1..MAX_ARGON2_PARALLELISM &&
            params.memoryKiB.toLong() * params.iterations <= MAX_ARGON2_WORK_KIB_PASSES

    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    fun newDataKey(): ByteArray = randomBytes(DK_BYTES)

    /** VLT-01: is [iterations] a count a stored record may legitimately claim? */
    fun isValidIterationCount(iterations: Int): Boolean =
        iterations in 1..MAX_PBKDF2_ITERATIONS

    /**
     * Derives the password wrapping key. VLT-01 boundary defence: the
     * parameters are validated BEFORE any derivation runs, so a bad
     * count/salt fails fast instead of throwing deep inside PBEKeySpec
     * or deriving effectively forever. VLT-02: this function does NOT
     * wipe [password] — ownership stays with the caller (Vault wipes
     * at its own entry points; see Vault's KDoc).
     */
    fun derivePasswordKey(password: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        require(salt.isNotEmpty()) { "salt must not be empty" }
        require(isValidIterationCount(iterations)) { "iteration count out of range" }
        val spec = PBEKeySpec(password, salt, iterations, DK_BYTES * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * CMP-16: derives the v3 password wrapping key with
     * Argon2id via Bouncy Castle's pure-Java generator (the
     * same pinned bcprov the key engine already uses for
     * Keccak/RIPEMD160 — audited upstream, no new dependency,
     * no native code). Parameters are validated BEFORE any
     * allocation (VLT-01). The password is UTF-8 encoded into
     * a throwaway array that is wiped here; [password] itself
     * stays caller-owned, exactly as [derivePasswordKey].
     */
    fun deriveArgon2idKey(
        password: CharArray,
        salt: ByteArray,
        params: Argon2Params = Argon2Params(),
    ): ByteArray {
        require(salt.size >= MIN_ARGON2_SALT_BYTES) { "argon2id salt too short" }
        require(isValidArgon2Params(params)) { "argon2id parameters out of range" }
        // UTF-8 via a CharBuffer so no immutable String copy
        // of the password is created.
        val encoded = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(password))
        val passwordBytes = ByteArray(encoded.remaining()).also { encoded.get(it) }
        try {
            val generator = org.bouncycastle.crypto.generators.Argon2BytesGenerator()
            generator.init(
                org.bouncycastle.crypto.params.Argon2Parameters
                    .Builder(org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_id)
                    .withSalt(salt)
                    .withParallelism(params.parallelism)
                    .withMemoryAsKB(params.memoryKiB)
                    .withIterations(params.iterations)
                    .build(),
            )
            val out = ByteArray(DK_BYTES)
            generator.generateBytes(passwordBytes, out)
            return out
        } finally {
            wipe(passwordBytes)
        }
    }

    /** AES-256-GCM seal: returns IV || ciphertext+tag. */
    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        // DL-270: the vault's keys are 32 bytes by construction
        // (DK_BYTES / PBKDF2 output); a shorter key handed here
        // would silently downgrade the wrap to AES-128/192.
        require(key.size == DK_BYTES) { "seal expects a 32-byte key" }
        val iv = randomBytes(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(plaintext)
    }

    /** Opens a blob produced by [seal]. Throws on tamper / wrong key / wrong AAD. */
    fun open(key: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray {
        // DL-270: as in seal — 32-byte keys only.
        require(key.size == DK_BYTES) { "open expects a 32-byte key" }
        require(blob.size > IV_BYTES) { "blob too short" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ct = blob.copyOfRange(IV_BYTES, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ct)
    }

    fun newSalt(): ByteArray = randomBytes(SALT_BYTES)

    fun wipe(bytes: ByteArray?) { bytes?.fill(0) }

    /** VLT-02: zero-fills (was a space fill — overwriting, but non-standard). */
    fun wipe(chars: CharArray?) { chars?.fill('\u0000') }
}
