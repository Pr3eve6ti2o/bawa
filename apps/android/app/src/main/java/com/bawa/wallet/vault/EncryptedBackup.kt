package com.bawa.wallet.vault

import java.util.Base64

/**
 * RECHECK F3 (RSRCH-053): password-encrypted local backup file.
 *
 * Format (JSON, UTF-8):
 * ```
 * {"magic":"bawa-wallet-backup","version":2,
 *  "kdf":"argon2id","argonMemoryKiB":19456,"argonIterations":2,
 *  "argonParallelism":1,"salt":"<b64>","blob":"<b64 IV||ct+tag>"}
 * CMP-16: v2 exports are Argon2id; v1 PBKDF2 files still import.
 * ```
 * The plaintext is the vault payload (WalletSecrets JSON) —
 * it exists only in memory during export/import; the file
 * never contains the phrase, an API key, or any plaintext
 * secret. Crypto is the vault's own envelope (VaultCrypto):
 * PBKDF2-HMAC-SHA256 at the vault's iteration count, a fresh
 * random salt, AES-256-GCM with an AAD binding the blob to
 * this format so it cannot be swapped into a vault slot.
 *
 * Import fails closed: wrong magic/version, an out-of-range
 * iteration count (the VLT-01 bound — a tampered file cannot
 * make import derive forever), a malformed blob, or a wrong
 * password all refuse with a named reason and import nothing.
 */
object EncryptedBackup {

    const val MAGIC = "bawa-wallet-backup"
    const val VERSION = 2
    const val FILE_NAME = "bawa-wallet-backup.json"

    /** Minimum backup-password length (the onboarding password rule). */
    const val MIN_PASSWORD_CHARS = 8

    /**
     * DEEPTEST: hard size cap for a backup file. A real export
     * is ~1 KB (fixed fields + a vault payload); 1 MiB is three
     * orders of magnitude of headroom and still refuses the
     * multi-hundred-MB pick that used to OOM on readBytes().
     */
    const val MAX_BACKUP_BYTES = 1_048_576

    /**
     * Reads a picked backup file with the cap enforced DURING
     * the read (never materialises more than the cap + one
     * chunk), returning the text or throwing with the clean,
     * user-facing reason. The Settings picker must call this
     * instead of readBytes() — see deeptest/fragments/fixes-b.md.
     */
    fun readCapped(input: java.io.InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > MAX_BACKUP_BYTES) {
                throw IllegalArgumentException(
                    "That file is too large to be a wallet backup.",
                )
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun aad(version: Int) = "bawa-wallet-backup-v$version".toByteArray(Charsets.UTF_8)
    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()

    sealed interface ImportResult {
        data class Ok(val secrets: WalletSecrets) : ImportResult
        data class Fail(val reason: String) : ImportResult
    }

    /**
     * Encrypts [secrets] under [password] (wiped by the caller;
     * this function does not retain it). Returns the file text.
     */
    fun export(secrets: WalletSecrets, password: CharArray): String {
        require(password.size >= MIN_PASSWORD_CHARS) {
            "backup password must be at least $MIN_PASSWORD_CHARS characters"
        }
        val salt = VaultCrypto.newSalt()
        val key = VaultCrypto.deriveArgon2idKey(password, salt)
        val payload = secrets.toPayload()
        try {
            val blob = VaultCrypto.seal(key, payload, aad(VERSION))
            return buildString {
                append("{\"magic\":\"").append(MAGIC).append("\",")
                append("\"version\":").append(VERSION).append(',')
                append("\"kdf\":\"argon2id\",")
                append("\"argonMemoryKiB\":").append(VaultCrypto.ARGON2_MEMORY_KIB).append(',')
                append("\"argonIterations\":").append(VaultCrypto.ARGON2_ITERATIONS).append(',')
                append("\"argonParallelism\":").append(VaultCrypto.ARGON2_PARALLELISM).append(',')
                append("\"salt\":\"").append(b64e.encodeToString(salt)).append("\",")
                append("\"blob\":\"").append(b64e.encodeToString(blob)).append("\"}")
            }
        } finally {
            VaultCrypto.wipe(key)
            VaultCrypto.wipe(payload)
        }
    }

    /** Decrypts a backup file's [text] under [password]. */
    fun import(text: String, password: CharArray): ImportResult {
        // DEEPTEST: even a caller that already read the file
        // unbounded cannot push an oversized text through the
        // parser/KDF — clean refusal, nothing imported.
        if (text.length > MAX_BACKUP_BYTES) {
            return ImportResult.Fail("That file is too large to be a wallet backup.")
        }
        val fields = parseFlatJson(text)
            ?: return ImportResult.Fail("This is not a wallet backup file.")
        if (fields["magic"] != MAGIC) {
            return ImportResult.Fail("This is not a wallet backup file.")
        }
        val version = fields["version"]?.toIntOrNull()
        if (version != 1 && version != VERSION) {
            return ImportResult.Fail("Unsupported backup version.")
        }
        // KDF must agree with version (CMP-16): v1 PBKDF2, v2 Argon2id.
        val argonParams = if (version == VERSION) {
            if (fields["kdf"] != "argon2id") {
                return ImportResult.Fail("Unsupported backup key derivation.")
            }
            val params = VaultCrypto.Argon2Params(
                fields["argonMemoryKiB"]?.toIntOrNull() ?: -1,
                fields["argonIterations"]?.toIntOrNull() ?: -1,
                fields["argonParallelism"]?.toIntOrNull() ?: -1,
            )
            if (!VaultCrypto.isValidArgon2Params(params)) {
                return ImportResult.Fail("Backup file is malformed.")
            }
            params
        } else {
            if (fields["kdf"] != "PBKDF2-HMAC-SHA256") {
                return ImportResult.Fail("Unsupported backup key derivation.")
            }
            val iterations = fields["iterations"]?.toIntOrNull()
                ?: return ImportResult.Fail("Backup file is malformed.")
            if (!VaultCrypto.isValidIterationCount(iterations)) {
                return ImportResult.Fail("Backup file is malformed.")
            }
            null
        }
        val salt = fields["salt"]?.let { runCatching { b64d.decode(it) }.getOrNull() }
            ?: return ImportResult.Fail("Backup file is malformed.")
        val blob = fields["blob"]?.let { runCatching { b64d.decode(it) }.getOrNull() }
            ?: return ImportResult.Fail("Backup file is malformed.")
        if (salt.isEmpty() || blob.size <= 12) {
            return ImportResult.Fail("Backup file is malformed.")
        }
        if (argonParams != null && salt.size < VaultCrypto.MIN_ARGON2_SALT_BYTES) {
            return ImportResult.Fail("Backup file is malformed.")
        }
        val key = if (argonParams != null) {
            VaultCrypto.deriveArgon2idKey(password, salt, argonParams)
        } else {
            VaultCrypto.derivePasswordKey(
                password, salt, fields.getValue("iterations").toInt(),
            )
        }
        val payload = try {
            VaultCrypto.open(key, blob, aad(version))
        } catch (e: Exception) {
            return ImportResult.Fail("Wrong backup password, or the file is damaged.")
        } finally {
            VaultCrypto.wipe(key)
        }
        return try {
            val secrets = WalletSecrets.fromPayload(payload)
            if (secrets.mnemonic.isBlank()) {
                ImportResult.Fail("Backup file holds no wallet.")
            } else {
                ImportResult.Ok(secrets)
            }
        } catch (e: Exception) {
            ImportResult.Fail("Backup file is damaged.")
        } finally {
            VaultCrypto.wipe(payload)
        }
    }

    /**
     * Minimal flat-object JSON reader for this format: string
     * and integer values only, no nesting. Anything else is
     * malformed — the file is ours and the shape is fixed.
     */
    private fun parseFlatJson(text: String): Map<String, String>? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        val out = mutableMapOf<String, String>()
        var i = 1
        fun skipWs() { while (i < trimmed.length && trimmed[i].isWhitespace()) i++ }
        fun readString(): String? {
            if (i >= trimmed.length || trimmed[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < trimmed.length) {
                val c = trimmed[i]
                when {
                    c == '"' -> { i++; return sb.toString() }
                    c == '\\' -> {
                        if (i + 1 >= trimmed.length) return null
                        when (trimmed[i + 1]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> return null
                        }
                        i += 2
                    }
                    else -> { sb.append(c); i++ }
                }
            }
            return null
        }
        skipWs()
        if (i < trimmed.length && trimmed[i] == '}') return out
        while (true) {
            skipWs()
            val key = readString() ?: return null
            skipWs()
            if (i >= trimmed.length || trimmed[i] != ':') return null
            i++
            skipWs()
            val value = if (i < trimmed.length && trimmed[i] == '"') {
                readString() ?: return null
            } else {
                val start = i
                while (i < trimmed.length && (trimmed[i].isDigit() || trimmed[i] == '-')) i++
                if (start == i) return null
                trimmed.substring(start, i)
            }
            if (out.put(key, value) != null) return null // repeated key
            skipWs()
            if (i >= trimmed.length) return null
            when (trimmed[i]) {
                ',' -> i++
                '}' -> return if (i == trimmed.length - 1) out else null
                else -> return null
            }
        }
    }
}
