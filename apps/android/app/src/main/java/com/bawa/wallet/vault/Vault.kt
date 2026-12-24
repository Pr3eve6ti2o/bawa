package com.bawa.wallet.vault

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64

/**
 * The vault. Holds the decrypted Data Key ONLY while unlocked.
 *
 * Lock semantics (audit DA-011 regression rule): [lock] wipes the data key and
 * drops every reference; after lock, [withPayload] throws.
 * There is no signer or key handle outside this class to survive a lock.
 *
 * On-disk format (JSON, no secrets in clear — every secret field is a GCM blob):
 *  saltB64, iterations, passwordWrappedDkB64, deviceWrappedDkB64, payloadCipherB64
 *
 * Format discipline (IMPORTEDB7/A1 v2; CMP-16 v3): every GCM blob's
 * AAD binds the record version (`bawa-vault/pw-wrap/v3` and
 * siblings); new writes are v3 with an Argon2id password wrap.
 * The password KDF is read from the record (`kdf`): a PBKDF2
 * v1/v2 record still opens via PBKDF2, then transparently
 * migrates (fresh salt, Argon2id re-wrap, payload re-sealed
 * under v3) before password unlock returns. A device-path
 * unlock has no password, so it migrates only its own slots —
 * a record may legitimately read version 3 with
 * `kdf="pbkdf2"` until the next password unlock. Unlock tries
 * the v3, v2, then v1 AAD per
 * slot — a v1 vault therefore always still opens, and a v1 success
 * migrates (re-seals every slot the current unlock material permits
 * under v2, persists, then swaps the in-memory record) before the
 * unlock returns. A migration whose persist fails leaves the v1
 * record on disk AND in memory untouched and the unlock still
 * succeeds — the vault stays usable and the next unlock retries.
 * `version` is the newest format the record has been touched by:
 * a record may legitimately hold a v1 blob after migration (the
 * device slot, until the biometric path migrates it); the per-slot
 * v2-then-v1 fallback is what makes that safe. Consequence, pinned
 * by test: flipping the version field between the two KNOWN versions
 * does not strand the vault; flipping it to an UNKNOWN version is
 * rejected at load, and flipping the iteration count fails the open.
 * Unknown JSON fields are rejected (strict parse for known versions)
 * and files over 1 MiB are refused before any read/parse.
 *
 * Password ownership (VLT-02): every password-taking entry point in
 * this class ([create], [createWithDeviceCipher],
 * [unlockWithPassword], [verifyPassword], [changePassword]) TAKES
 * OWNERSHIP of the CharArray passed to it and wipes it before
 * returning. Callers must hand over a throwaway array (the production
 * call sites all pass a fresh `String.toCharArray()`) and must not
 * reuse it. Arrays a caller keeps for its own purposes — and the
 * immutable Strings passwords are typed into — remain the CALLER's
 * responsibility; the vault never reaches into caller-owned arrays
 * it was not handed.
 *
 * Unlock throttling (DL-276): this module deliberately imposes
 * no attempt counter — for an offline vault a counter cannot
 * bind an attacker holding the file, and one here must never
 * lock a legitimate user out of the password path. On-device
 * throttling lives in the UI layer (the unlock screen's
 * biometric lockout policy); the vault's own cost control is
 * the PBKDF2 derivation itself (600k iterations per attempt).
 */
class Vault private constructor(
    private val file: File,
    private var record: Record,
    private var dataKey: ByteArray?,
) {
    @Serializable
    private data class Record(
        // DEEP-FIX (DL-271): an explicit format version.
        // Defaulted, so every pre-existing vault file reads
        // as version 1; a future field-SEMANTIC change now
        // has something to branch on (previously compatibility
        // rested on the AAD /v1 suffixes and lenient JSON).
        val version: Int = 1,
        val saltB64: String,
        val iterations: Int,
        // CMP-16 (v3): password KDF identity + Argon2id
        // parameters. Defaulted so every v1/v2 file parses
        // as the PBKDF2 record it is; a v3 Argon2id record
        // carries iterations=0 and its parameters here.
        val kdf: String = "pbkdf2", // KDF_PBKDF2
        val argonMemoryKiB: Int = 0,
        val argonIterations: Int = 0,
        val argonParallelism: Int = 0,
        val passwordWrappedDkB64: String,
        val deviceWrappedDkB64: String? = null,
        val payloadCipherB64: String? = null,
    ) {
        // IMPORTEDB8 (A6): the generated toString would print the
        // wrapped-key and payload ciphertexts. They are not
        // plaintext, but key material in a log line is bad
        // hygiene regardless — redact to shape only.
        override fun toString(): String =
            "Record(version=$version, iterations=$iterations, kdf=$kdf, " +
                "salt=<redacted>, passwordWrappedDk=<redacted>, " +
                "deviceWrappedDk=${if (deviceWrappedDkB64 == null) "null" else "<redacted>"}, " +
                "payloadCipher=${if (payloadCipherB64 == null) "null" else "<redacted>"})"
    }

    val isUnlocked: Boolean get() = dataKey != null

    // BUGFIX B4b (OP-DEVICE-CIPHER): set when the device slot
    // opened under the LEGACY AAD — that blob still needs a
    // re-seal under the current AAD, which only an authenticated
    // ENCRYPT cipher can do (the unwrap cipher cannot). The UI
    // offers the re-seal after unlock; [resealDeviceWrap] clears
    // it. Session-only: a fresh load re-derives it at unlock.
    @Volatile
    var deviceWrapNeedsReseal: Boolean = false
        private set

    companion object {
        // IMPORTEDB7/A1: the format version new writes carry, and the
        // legacy version every vault this app has ever written
        // before this batch carries.
        const val CURRENT_FORMAT_VERSION = 3
        const val LEGACY_FORMAT_VERSION = 1
        const val KDF_PBKDF2 = "pbkdf2"
        const val KDF_ARGON2ID = "argon2id"
        // IMPORTEDB7/A1: pre-parse size cap — a real record is ~1 KB;
        // anything over 1 MiB is refused before reading/parsing.
        const val MAX_VAULT_FILE_BYTES = 1_048_576L

        // AAD purpose binding, versioned (IMPORTEDB7/A1): the version
        // rides in the AAD string itself, so a blob sealed for
        // one version cannot be transplanted into the other
        // version's slot without failing the GCM tag check.
        private fun aadPw(version: Int): ByteArray =
            "bawa-vault/pw-wrap/v$version".toByteArray()
        private fun aadDev(version: Int): ByteArray =
            "bawa-vault/dev-wrap/v$version".toByteArray()
        private fun aadPayload(version: Int): ByteArray =
            "bawa-vault/payload/v$version".toByteArray()

        // DEEP-FIX (DL-271): encodeDefaults so the Record's
        // version field is actually written to disk (kotlinx
        // omits default-valued fields otherwise).
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        // IMPORTEDB7/A1: strict parse for known versions — unknown
        // fields are rejected, never silently accepted.
        private val jsonStrict = Json { ignoreUnknownKeys = false; encodeDefaults = true }
        private val b64e = Base64.getEncoder()
        private val b64d = Base64.getDecoder()

        /** Lenient peek: reads only `version` (absent ⇒ 1). */
        @Serializable
        private data class VersionPeek(val version: Int = LEGACY_FORMAT_VERSION)

        /**
         * Opens a GCM blob trying the v3, v2, then v1
         * AAD. Returns the plaintext and the AAD version that
         * opened it, or null when neither opens. A failed attempt
         * returns no plaintext (GCM verifies the tag before
         * releasing anything), so nothing needs wiping here.
         */
        private fun openWithFallback(
            key: ByteArray,
            blob: ByteArray,
            aadFor: (Int) -> ByteArray,
        ): Pair<ByteArray, Int>? {
            for (version in listOf(CURRENT_FORMAT_VERSION, 2, LEGACY_FORMAT_VERSION)) {
                try {
                    return VaultCrypto.open(key, blob, aadFor(version)) to version
                } catch (e: Exception) {
                    // Try the other AAD version.
                }
            }
            return null
        }

        fun exists(file: File): Boolean = file.exists()

        /**
         * Creates a new vault protecting [payload] (the seed material) with [password].
         *
         * VLT-02 ownership: this call TAKES OWNERSHIP of [password] —
         * once the entry guard passes, the array is wiped
         * ([VaultCrypto.wipe]) on every path out of this method,
         * success or failure. Callers must not reuse it afterwards.
         */
        /**
         * TEST-ONLY device-key seam (DL-268): a non-null
         * [deviceKey] wraps the data key with RAW key bytes —
         * the weaker model the production path avoids
         * (production uses [createWithDeviceCipher], where the
         * key never leaves the Keystore). This entry exists so
         * the JVM suite can exercise the device-wrap slot
         * without a Keystore; production callers must pass
         * null or use the cipher entry. Fenced by contract —
         * do not wire a real raw key through here.
         */
        fun create(file: File, password: CharArray, payload: ByteArray, deviceKey: ByteArray?): Vault {
            require(!file.exists()) { "vault already exists" }
            try {
                val salt = VaultCrypto.newSalt()
                val dk = VaultCrypto.newDataKey()
                val pwKey = VaultCrypto.deriveArgon2idKey(password, salt)
                try {
                    val record = Record(
                        version = CURRENT_FORMAT_VERSION,
                        saltB64 = b64e.encodeToString(salt),
                        iterations = 0,
                        kdf = KDF_ARGON2ID,
                        argonMemoryKiB = VaultCrypto.ARGON2_MEMORY_KIB,
                        argonIterations = VaultCrypto.ARGON2_ITERATIONS,
                        argonParallelism = VaultCrypto.ARGON2_PARALLELISM,
                        passwordWrappedDkB64 = b64e.encodeToString(VaultCrypto.seal(pwKey, dk, aadPw(CURRENT_FORMAT_VERSION))),
                        deviceWrappedDkB64 = deviceKey?.let { b64e.encodeToString(VaultCrypto.seal(it, dk, aadDev(CURRENT_FORMAT_VERSION))) },
                        payloadCipherB64 = b64e.encodeToString(VaultCrypto.seal(dk, payload, aadPayload(CURRENT_FORMAT_VERSION))),
                    )
                    val vault = Vault(file, record, dk.copyOf())
                    vault.persist()
                    return vault
                } finally {
                    VaultCrypto.wipe(pwKey)
                    VaultCrypto.wipe(dk)
                }
            } finally {
                VaultCrypto.wipe(password)
            }
        }

        /**
         * Loads a locked vault from disk.
         *
         * VLT-01: the decoded record is validated ([Record.isWellFormed])
         * before it is trusted — a corrupt or tampered record is rejected
         * here with [IllegalArgumentException] (fail closed: no vault
         * object is handed out) instead of crashing or hanging later at
         * unlock. This is load's existing contract shape — it already
         * threw on unreadable/malformed JSON. A record written by this
         * app always passes validation.
         *
         * IMPORTEDB7/A1: two-phase load. (1) Files over
         * [MAX_VAULT_FILE_BYTES] are refused before any read or
         * parse. (2) A lenient peek reads only `version` (absent ⇒
         * 1); an unknown version is rejected. (3) The record is
         * then parsed STRICTLY (unknown fields rejected) over
         * exactly the known field set.
         */
        fun load(file: File): Vault {
            require(file.length() <= MAX_VAULT_FILE_BYTES) {
                "Vault file exceeds the $MAX_VAULT_FILE_BYTES-byte size cap."
            }
            val text = file.readText()
            val peek = json.decodeFromString<VersionPeek>(text)
            require(peek.version in LEGACY_FORMAT_VERSION..CURRENT_FORMAT_VERSION) {
                "Unknown vault format version ${peek.version}."
            }
            val record = jsonStrict.decodeFromString<Record>(text)
            require(record.isWellFormed()) { "Vault record is malformed or has been tampered with." }
            return Vault(file, record, null)
        }

        /**
         * VLT-01: structural validation of a stored record, applied at
         * [load] and re-checked at the password entry points before any
         * derivation runs. Every field the unlock paths consume must be
         * well-formed Base64, the salt must be non-empty, and the stored
         * iteration count must sit inside the sane bound
         * ([VaultCrypto.isValidIterationCount]). Nothing here relaxes a
         * derivation: a record that passes is used with exactly its
         * stored parameters, as before.
         */
        private fun Record.isWellFormed(): Boolean {
            // CMP-16: KDF identity and parameters must agree —
            // Argon2id is v3, bounded, iterations=0; PBKDF2 is
            // bounded with no Argon2 fields. Else fail closed
            // before any derivation allocates or runs.
            when (kdf) {
                KDF_PBKDF2 -> {
                    if (!VaultCrypto.isValidIterationCount(iterations)) return false
                    if (argonMemoryKiB != 0 || argonIterations != 0 || argonParallelism != 0) return false
                }
                KDF_ARGON2ID -> {
                    if (version != CURRENT_FORMAT_VERSION) return false
                    if (iterations != 0) return false
                    if (!VaultCrypto.isValidArgon2Params(argonParams())) return false
                }
                else -> return false
            }
            val salt = decodeOrNull(saltB64) ?: return false
            if (salt.isEmpty()) return false
            if (kdf == KDF_ARGON2ID && salt.size < VaultCrypto.MIN_ARGON2_SALT_BYTES) return false
            val wrapped = decodeOrNull(passwordWrappedDkB64) ?: return false
            if (wrapped.isEmpty()) return false
            if (deviceWrappedDkB64 != null && decodeOrNull(deviceWrappedDkB64) == null) return false
            if (payloadCipherB64 != null && decodeOrNull(payloadCipherB64) == null) return false
            return true
        }

        private fun Record.argonParams(): VaultCrypto.Argon2Params =
            VaultCrypto.Argon2Params(argonMemoryKiB, argonIterations, argonParallelism)

        /** Derives with the record's own KDF — PBKDF2 read path kept for v1/v2. */
        private fun deriveForRecord(record: Record, password: CharArray, salt: ByteArray): ByteArray =
            if (record.kdf == KDF_ARGON2ID) {
                VaultCrypto.deriveArgon2idKey(password, salt, record.argonParams())
            } else {
                VaultCrypto.derivePasswordKey(password, salt, record.iterations)
            }

        private fun decodeOrNull(value: String): ByteArray? =
            try {
                b64d.decode(value)
            } catch (e: IllegalArgumentException) {
                null
            }

        /**
         * Creates a vault whose data key is additionally wrapped by an already
         * Keystore-initialised [wrapCipher] (post-biometric-auth). The stored
         * device blob is IV || ciphertext, matching AndroidKeystoreProvider.
         *
         * VLT-02 ownership: as [create] — this call TAKES OWNERSHIP of
         * [password] and wipes it on every path out, once the entry
         * guard passes. Callers must not reuse it afterwards.
         */
        fun createWithDeviceCipher(
            file: File,
            password: CharArray,
            payload: ByteArray,
            wrapCipher: javax.crypto.Cipher,
        ): Vault {
            require(!file.exists()) { "vault already exists" }
            try {
                val salt = VaultCrypto.newSalt()
                val dk = VaultCrypto.newDataKey()
                val pwKey = VaultCrypto.deriveArgon2idKey(password, salt)
                try {
                    wrapCipher.updateAAD(aadDev(CURRENT_FORMAT_VERSION))
                    val deviceBlob = wrapCipher.iv + wrapCipher.doFinal(dk)
                    val record = Record(
                        version = CURRENT_FORMAT_VERSION,
                        saltB64 = b64e.encodeToString(salt),
                        iterations = 0,
                        kdf = KDF_ARGON2ID,
                        argonMemoryKiB = VaultCrypto.ARGON2_MEMORY_KIB,
                        argonIterations = VaultCrypto.ARGON2_ITERATIONS,
                        argonParallelism = VaultCrypto.ARGON2_PARALLELISM,
                        passwordWrappedDkB64 = b64e.encodeToString(VaultCrypto.seal(pwKey, dk, aadPw(CURRENT_FORMAT_VERSION))),
                        deviceWrappedDkB64 = b64e.encodeToString(deviceBlob),
                        payloadCipherB64 = b64e.encodeToString(VaultCrypto.seal(dk, payload, aadPayload(CURRENT_FORMAT_VERSION))),
                    )
                    val vault = Vault(file, record, dk.copyOf())
                    vault.persist()
                    return vault
                } finally {
                    VaultCrypto.wipe(pwKey)
                    VaultCrypto.wipe(dk)
                }
            } finally {
                VaultCrypto.wipe(password)
            }
        }
    }

    /** IV of the stored device-wrapped blob, so the UI can build the Keystore unwrap cipher. */
    // DEEP-FIX (DL-273): the entry points below are
    // @Synchronized on the vault instance — lock() can no
    // longer wipe the data-key array while an in-flight
    // withPayload is decrypting with it (the interleaving
    // used to be undefined; the class now states and
    // enforces its contract).
    @Synchronized
    fun deviceWrapIv(): ByteArray? {
        val wrapped = record.deviceWrappedDkB64 ?: return null
        // VLT-01: a tampered (non-Base64) blob reads as "no device wrap",
        // never as an uncaught decode exception.
        val blob = decodeOrNull(wrapped) ?: return null
        return if (blob.size > 12) blob.copyOfRange(0, 12) else null
    }

    /** Unlock using an authenticated Keystore unwrap cipher (biometric path).
     *
     * IMPORTEDB7/A1: tries the record-version device AAD first, then the others — a
     * vault whose device slot is still v1 (e.g. migrated via the
     * password path) keeps unlocking here. JCE: `doFinal` resets
     * the cipher to its post-init state even when it throws
     * (AEADBadTagException), so the same unwrap cipher can be
     * retried with the other AAD. A v1 success migrates the
     * payload under v2 (the device blob itself cannot be
     * re-sealed from an unwrap cipher — BUGFIX B4b: the unlock
     * sets [deviceWrapNeedsReseal] and the UI re-seals it with a
     * fresh authenticated wrap cipher via [resealDeviceWrap]);
     * a failed migration persist leaves the v1 record intact
     * and the unlock still succeeds.
     */
    @Synchronized
    fun unlockWithDeviceCipher(unwrapCipher: javax.crypto.Cipher): Boolean {
        check(dataKey == null) { "already unlocked" }
        val wrapped = record.deviceWrappedDkB64 ?: return false
        return try {
            // VLT-01: the decode sits INSIDE the guarded region — a
            // tampered blob fails closed as false, never as a throw.
            val blob = b64d.decode(wrapped)
            if (blob.size <= 12) return false
            val ct = blob.copyOfRange(12, blob.size)
            var unwrapped: ByteArray? = null
            var openedVersion = -1
            // BUGFIX B4b: try the record's own version first.
            // Reusing a cipher after a failed GCM tag check is
            // provider-dependent (observed flaky on SunJCE), so
            // the common case must succeed on the first attempt
            // and never depend on cipher reset; the other
            // version remains as fallback for flipped records.
            val order = (listOf(record.version, CURRENT_FORMAT_VERSION, 2, LEGACY_FORMAT_VERSION)).distinct()
            for (version in order) {
                try {
                    unwrapCipher.updateAAD(aadDev(version))
                    unwrapped = unwrapCipher.doFinal(ct)
                    openedVersion = version
                    break
                } catch (e: Exception) {
                    // Try the other AAD version.
                }
            }
            val dk = unwrapped ?: return false
            // DL-270: the unwrapped value becomes the data
            // key — anything but 32 bytes is not one.
            if (dk.size != 32) {
                VaultCrypto.wipe(dk)
                return false
            }
            dataKey = dk
            if (openedVersion < CURRENT_FORMAT_VERSION) {
                deviceWrapNeedsReseal = true
                try {
                    migratePayloadOnly(dk)
                } catch (e: Exception) {
                    // Migration deferred; the v1 record on disk
                    // and in memory is untouched, the vault stays
                    // usable, the next unlock retries.
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * IMPORTEDB7/A1 migration helper: re-seals the payload under the
     * current AAD and bumps the record to v3. Persist-before-swap
     * (DL-269): the in-memory record is swapped only after the
     * persist succeeds, so a failed persist leaves disk and
     * memory on the old record. A payload blob that cannot be
     * opened is left exactly as-is (still openable later via
     * the v2-then-v1 fallback) instead of stranding the vault.
     * Callers catch persist failures and carry on unlocked.
     */
    private fun migratePayloadOnly(dk: ByteArray) {
        val newRecord = record.copy(
            version = CURRENT_FORMAT_VERSION,
            payloadCipherB64 = resealPayloadCurrent(dk),
        )
        persist(newRecord)
        record = newRecord
    }

    /** Re-seals the stored payload under the current AAD; null stays null, an unopenable blob is returned unchanged. */
    private fun resealPayloadCurrent(dk: ByteArray): String? {
        val old = record.payloadCipherB64 ?: return null
        val plain = openWithFallback(dk, b64d.decode(old), ::aadPayload)?.first ?: return old
        try {
            return b64e.encodeToString(VaultCrypto.seal(dk, plain, aadPayload(CURRENT_FORMAT_VERSION)))
        } finally {
            VaultCrypto.wipe(plain)
        }
    }

    private fun persist(newRecord: Record = record) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        // AUD-038: fsync the tmp file before the rename and
        // CHECK the rename. writeText + an unchecked renameTo
        // meant a crash mid-write could leave a torn vault
        // file (or silently keep the old one while callers
        // believed the new record — e.g. a changed password —
        // had been saved).
        java.io.FileOutputStream(tmp).use { out ->
            // IMPORTEDB7/A1: strict writer — a written record holds
            // exactly the known fields, so a strict read of it
            // always succeeds.
            out.write(jsonStrict.encodeToString(newRecord).toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        check(tmp.renameTo(file)) { "Could not replace the vault file." }
        // DEEP-FIX (DL-269): fsync the containing DIRECTORY
        // after the rename — the tmp file was fsynced but the
        // rename itself was not durable across sudden power
        // loss (the AUD-038 fix stopped one step short).
        try {
            file.parentFile?.let { dir ->
                java.io.RandomAccessFile(dir, "r").use { it.fd.sync() }
            }
        } catch (e: java.io.IOException) {
            // B10: open/sync of a directory is an IO fault;
            // the completed persist still stands (below).
        } catch (e: SecurityException) {
            // A platform that cannot fsync a directory keeps
            // the file-level guarantee above; never fail a
            // completed persist over the directory step.
        }
    }

    /**
     * Unlock with password. Returns false (and stays locked) on wrong password.
     *
     * VLT-01: the record is validated and EVERY step (Base64 decode,
     * derivation, open) sits inside the guarded region — a corrupt or
     * tampered record fails closed as a clean false, never a throw,
     * never a hang. (Pre-fix the decode and derivation ran outside the
     * try, so bad Base64 / iterations <= 0 crashed and a huge stored
     * iteration count was honoured literally.)
     *
     * VLT-02 ownership: this call TAKES OWNERSHIP of [password] and
     * wipes it in the finally on every path out, success or failure.
     * Callers must not reuse it afterwards.
     *
     * IMPORTEDB7/A1: the password wrap is tried with the v3, v2, then v1
     * AAD. A pre-v3/PBKDF2 success migrates (Argon2id) before returning
     * true: the password wrap AND the payload are re-sealed under
     * v2 and persisted (persist-before-swap). Wrong password fails
     * under BOTH AADs and changes nothing on disk. A failed
     * migration persist leaves the v1 vault intact and usable —
     * the unlock still succeeds and the next unlock retries.
     * (The device wrap cannot be re-sealed here — its key is not
     * available on this path — so it stays v1 until the device
     * path migrates it; it keeps working via the fallback.)
     */
    @Synchronized
    fun unlockWithPassword(password: CharArray): Boolean {
        check(dataKey == null) { "already unlocked" }
        var pwKey: ByteArray? = null
        try {
            if (!record.isWellFormed()) return false
            val salt = b64d.decode(record.saltB64)
            pwKey = deriveForRecord(record, password, salt)
            val opened = openWithFallback(pwKey, b64d.decode(record.passwordWrappedDkB64), ::aadPw)
                ?: return false
            val (unwrapped, openedVersion) = opened
            // DL-270: as at the device path — the unwrapped
            // data key is 32 bytes or the unlock fails closed.
            if (unwrapped.size != 32) {
                VaultCrypto.wipe(unwrapped)
                return false
            }
            dataKey = unwrapped
            // CMP-16 transparent migration: any pre-v3 slot or
            // a PBKDF2 wrap re-wraps under Argon2id with a
            // fresh salt before this unlock returns. The
            // password is still live here (wiped in finally).
            if (openedVersion < CURRENT_FORMAT_VERSION || record.kdf != KDF_ARGON2ID) {
                var argonKey: ByteArray? = null
                try {
                    val newSalt = VaultCrypto.newSalt()
                    argonKey = VaultCrypto.deriveArgon2idKey(password, newSalt)
                    val newRecord = record.copy(
                        version = CURRENT_FORMAT_VERSION,
                        saltB64 = b64e.encodeToString(newSalt),
                        iterations = 0,
                        kdf = KDF_ARGON2ID,
                        argonMemoryKiB = VaultCrypto.ARGON2_MEMORY_KIB,
                        argonIterations = VaultCrypto.ARGON2_ITERATIONS,
                        argonParallelism = VaultCrypto.ARGON2_PARALLELISM,
                        passwordWrappedDkB64 = b64e.encodeToString(
                            VaultCrypto.seal(argonKey, unwrapped, aadPw(CURRENT_FORMAT_VERSION)),
                        ),
                        payloadCipherB64 = resealPayloadCurrent(unwrapped),
                    )
                    persist(newRecord)
                    record = newRecord
                    if (newRecord.deviceWrappedDkB64 != null) deviceWrapNeedsReseal = true
                } catch (e: Exception) {
                    // Migration deferred; the old record on disk
                    // and in memory is untouched, the vault stays
                    // usable, the next unlock retries.
                } finally {
                    VaultCrypto.wipe(argonKey)
                }
            }
            return true
        } catch (e: Exception) {
            return false
        } finally {
            VaultCrypto.wipe(pwKey)
            VaultCrypto.wipe(password)
        }
    }

    /**
     * Checks a password against the stored record WITHOUT unlocking or
     * touching session state (B16: gates the Settings recovery-phrase
     * reveal). The unwrapped data key is wiped before returning.
     *
     * VLT-01: same fail-closed discipline as [unlockWithPassword] —
     * validation first, decode/derive/open all guarded, a malformed
     * record is a clean false.
     *
     * VLT-02 ownership: this call TAKES OWNERSHIP of [password] and
     * wipes it in the finally on every path out. Callers must not
     * reuse it afterwards.
     *
     * IMPORTEDB7/A1: tries the v3/v2/v1 AADs — and migrates
     * nothing. A read-only check must never mutate the record.
     */
    @Synchronized
    fun verifyPassword(password: CharArray): Boolean {
        var pwKey: ByteArray? = null
        try {
            if (!record.isWellFormed()) return false
            val salt = b64d.decode(record.saltB64)
            pwKey = deriveForRecord(record, password, salt)
            val opened = openWithFallback(pwKey, b64d.decode(record.passwordWrappedDkB64), ::aadPw)
                ?: return false
            VaultCrypto.wipe(opened.first)
            return true
        } catch (e: Exception) {
            return false
        } finally {
            VaultCrypto.wipe(pwKey)
            VaultCrypto.wipe(password)
        }
    }

    /**
     * Unlock with a raw device wrapping key — the TEST-ONLY
     * counterpart of [create]'s deviceKey seam (DL-268).
     * Production unlocks via [unlockWithDeviceCipher].
     *
     * IMPORTEDB7/A1: tries the record-version device AAD first, then the others.
     * A v1 success migrates before returning true: the device
     * wrap AND the payload are re-sealed under v2 and persisted
     * (persist-before-swap). The password wrap cannot be
     * re-sealed here — no password on this path — so it stays
     * v1 until the password path migrates it; it keeps working
     * via the fallback. A failed migration persist leaves the
     * v1 record intact and the unlock still succeeds.
     */
    @Synchronized
    fun unlockWithDeviceKey(deviceKey: ByteArray): Boolean {
        check(dataKey == null) { "already unlocked" }
        val wrapped = record.deviceWrappedDkB64 ?: return false
        return try {
            val opened = openWithFallback(deviceKey, b64d.decode(wrapped), ::aadDev)
                ?: return false
            val (unwrapped, openedVersion) = opened
            if (unwrapped.size != 32) {
                VaultCrypto.wipe(unwrapped)
                return false
            }
            dataKey = unwrapped
            if (openedVersion < CURRENT_FORMAT_VERSION) {
                try {
                    val newRecord = record.copy(
                        version = CURRENT_FORMAT_VERSION,
                        deviceWrappedDkB64 = b64e.encodeToString(
                            VaultCrypto.seal(deviceKey, unwrapped, aadDev(CURRENT_FORMAT_VERSION)),
                        ),
                        payloadCipherB64 = resealPayloadCurrent(unwrapped),
                    )
                    persist(newRecord)
                    record = newRecord
                    deviceWrapNeedsReseal = false
                } catch (e: Exception) {
                    // Migration deferred; the v1 record on disk
                    // and in memory is untouched, the vault stays
                    // usable, the next unlock retries.
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Runs [block] with the decrypted payload; the copy is wiped afterwards.
     *
     * IMPORTEDB7/A1: the payload is opened with the v3/v2/v1 AADs — a payload sealed before migration still opens.
     */
    @Synchronized
    fun <T> withPayload(block: (ByteArray) -> T): T {
        val dk = dataKey ?: throw IllegalStateException("vault is locked")
        val cipher = record.payloadCipherB64 ?: throw IllegalStateException("no payload stored")
        val plain = openWithFallback(dk, b64d.decode(cipher), ::aadPayload)?.first
            ?: throw IllegalStateException("payload cannot be opened")
        try {
            return block(plain)
        } finally {
            VaultCrypto.wipe(plain)
        }
    }

    /** Replaces the stored payload (e.g. after import). Requires unlocked state.
     *
     * IMPORTEDB7/A1: sealed with the AAD of the record's own version —
     * on a migrated vault that is the current AAD.
     */
    @Synchronized
    fun storePayload(payload: ByteArray) {
        val dk = dataKey ?: throw IllegalStateException("vault is locked")
        // DL-269: persist BEFORE swapping the in-memory
        // record — a failed persist used to leave memory
        // diverged from disk (the session believed the new
        // payload was stored; a reload restored the old one).
        val newRecord = record.copy(
            payloadCipherB64 = b64e.encodeToString(VaultCrypto.seal(dk, payload, aadPayload(record.version))),
        )
        persist(newRecord)
        record = newRecord
    }

    /**
     * Changes the password: re-wraps the data key. Requires unlocked state.
     *
     * IMPORTEDB7/A1: sealed with the AAD of the record's own version —
     * on a migrated vault that is the current AAD.
     *
     * VLT-02 ownership: this call TAKES OWNERSHIP of [newPassword] and
     * wipes it in the finally on every path out. Callers must not
     * reuse it afterwards.
     */
    @Synchronized
    fun changePassword(newPassword: CharArray) {
        try {
            val dk = dataKey ?: throw IllegalStateException("vault is locked")
            val salt = VaultCrypto.newSalt()
            val pwKey = VaultCrypto.deriveArgon2idKey(newPassword, salt)
            try {
                // DL-269: persist first, swap after — a failed
                // persist must not leave the session believing
                // the NEW password is in force while disk
                // still opens with the old one.
                val newRecord = record.copy(
                    version = CURRENT_FORMAT_VERSION,
                    saltB64 = b64e.encodeToString(salt),
                    iterations = 0,
                    kdf = KDF_ARGON2ID,
                    argonMemoryKiB = VaultCrypto.ARGON2_MEMORY_KIB,
                    argonIterations = VaultCrypto.ARGON2_ITERATIONS,
                    argonParallelism = VaultCrypto.ARGON2_PARALLELISM,
                    passwordWrappedDkB64 = b64e.encodeToString(VaultCrypto.seal(pwKey, dk, aadPw(CURRENT_FORMAT_VERSION))),
                )
                persist(newRecord)
                record = newRecord
            } finally {
                VaultCrypto.wipe(pwKey)
            }
        } finally {
            VaultCrypto.wipe(newPassword)
        }
    }

    /**
     * BUGFIX B4b (OP-DEVICE-CIPHER): re-seals the device-wrapped
     * data key under the CURRENT AAD with an authenticated
     * Keystore ENCRYPT cipher. Requires unlocked state (the data
     * key is the plaintext). This is the migration the legacy
     * device slot could never do from an unwrap cipher, and the
     * same path re-binds the blob after a credential change
     * (a fresh wrap cipher over the new credential). Persist-
     * before-swap: a failed persist leaves the old blob — which
     * still opens via the AAD fallback — untouched. Returns
     * false (never throws) when locked or the cipher fails.
     */
    @Synchronized
    fun resealDeviceWrap(wrapCipher: javax.crypto.Cipher): Boolean {
        val dk = dataKey ?: return false
        return try {
            wrapCipher.updateAAD(aadDev(CURRENT_FORMAT_VERSION))
            val blob = wrapCipher.iv + wrapCipher.doFinal(dk)
            val newRecord = record.copy(
                version = CURRENT_FORMAT_VERSION,
                deviceWrappedDkB64 = b64e.encodeToString(blob),
            )
            persist(newRecord)
            record = newRecord
            deviceWrapNeedsReseal = false
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Locks the vault: wipes the data key. After this, no payload access is possible. */
    @Synchronized
    fun lock() {
        VaultCrypto.wipe(dataKey)
        dataKey = null
    }
}
