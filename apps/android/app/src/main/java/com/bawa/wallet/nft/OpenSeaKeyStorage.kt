package com.bawa.wallet.nft

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * SA-03: the runtime-minted OpenSea instant key at rest.
 *
 * The key used to sit in plaintext prefs beside ordinary
 * settings. It is now AES-256-GCM sealed under a dedicated
 * Android Keystore key (alias below, NOT user-auth-bound —
 * NFT reads run without a biometric prompt; this is a
 * low-value, ephemeral, read-only rate-limit key, never
 * user secret material and never in the vault payload).
 * Only the sealed blob (IV || ciphertext, Base64) is stored.
 *
 * Migration: a legacy plaintext entry is sealed on first
 * read and the plaintext entry removed in the same edit.
 * Fallback is clean, never plaintext: if sealing fails the
 * value is kept in memory for this process only and nothing
 * is written; if unsealing fails (key invalidated/corrupt
 * blob) the entry is cleared and null returned so the
 * caller re-mints. Clearing (save "") removes both entries.
 *
 * The seal/unseal + storage decisions are pure over injected
 * seams so unit tests exercise them with a JVM AES key;
 * [android] wires the real Keystore + prefs.
 */
class OpenSeaKeyStorage(
    private val readSealed: () -> String?,
    private val readLegacyPlaintext: () -> String?,
    private val writeSealed: (String?) -> Unit,
    private val clearLegacyPlaintext: () -> Unit,
    private val seal: (String) -> String,
    private val unseal: (String) -> String,
) {
    // Process-only fallback when the Keystore cannot seal:
    // the minted key still works this session, nothing
    // plaintext ever reaches disk.
    @Volatile
    private var memoryOnly: String? = null

    fun read(): String? {
        memoryOnly?.let { return it }
        readSealed()?.takeIf { it.isNotBlank() }?.let { blob ->
            val plain = runCatching { unseal(blob) }.getOrNull()
            if (plain.isNullOrBlank()) {
                // Corrupt/invalidated: clear and re-mint.
                writeSealed(null)
                clearLegacyPlaintext()
                return null
            }
            // A crash mid-migration can leave both entries;
            // the sealed one wins and plaintext is dropped.
            clearLegacyPlaintext()
            return plain
        }
        val legacy = readLegacyPlaintext()?.takeIf { it.isNotBlank() }
            ?: return null
        // Migrate plaintext -> sealed, then drop plaintext.
        val sealed = runCatching { seal(legacy) }.getOrNull()
        if (sealed != null) {
            writeSealed(sealed)
            clearLegacyPlaintext()
        } else {
            memoryOnly = legacy
            clearLegacyPlaintext()
        }
        return legacy
    }

    fun save(value: String) {
        if (value.isBlank()) {
            memoryOnly = null
            writeSealed(null)
            clearLegacyPlaintext()
            return
        }
        val sealed = runCatching { seal(value) }.getOrNull()
        if (sealed != null) {
            memoryOnly = null
            writeSealed(sealed)
            clearLegacyPlaintext()
        } else {
            memoryOnly = value
            writeSealed(null)
            clearLegacyPlaintext()
        }
    }

    companion object {
        const val SEALED_PREF = "opensea_instant_key_sealed"
        const val LEGACY_PREF = "opensea_instant_key"
        private const val KEY_ALIAS = "bawa_wallet_opensea_key"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12

        /** AES-GCM seal: Base64(IV || ciphertext). Pure. */
        fun sealWith(key: SecretKey, plain: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.getEncoder()
                .encodeToString(cipher.iv + body)
        }

        /** Inverse of [sealWith]; throws on any tamper. Pure. */
        fun unsealWith(key: SecretKey, blob: String): String {
            val raw = Base64.getDecoder().decode(blob)
            require(raw.size > IV_BYTES) { "sealed blob too short" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key,
                GCMParameterSpec(
                    GCM_TAG_BITS, raw.copyOfRange(0, IV_BYTES),
                ),
            )
            return String(
                cipher.doFinal(raw.copyOfRange(IV_BYTES, raw.size)),
                Charsets.UTF_8,
            )
        }

        private fun keystoreKey(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore")
                .apply { load(null) }
            (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
                ?.secretKey?.let { return it }
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
            )
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or
                        KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                        KeyProperties.ENCRYPTION_PADDING_NONE,
                    )
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }

        /** Real wiring: Keystore key + the app prefs file. */
        fun android(
            prefs: android.content.SharedPreferences,
        ): OpenSeaKeyStorage = OpenSeaKeyStorage(
            readSealed = { prefs.getString(SEALED_PREF, null) },
            readLegacyPlaintext = {
                prefs.getString(LEGACY_PREF, null)
            },
            writeSealed = { blob ->
                prefs.edit().apply {
                    if (blob == null) remove(SEALED_PREF)
                    else putString(SEALED_PREF, blob)
                }.apply()
            },
            clearLegacyPlaintext = {
                prefs.edit().remove(LEGACY_PREF).apply()
            },
            seal = { sealWith(keystoreKey(), it) },
            unseal = { unsealWith(keystoreKey(), it) },
        )
    }
}
