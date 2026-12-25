package com.bawa.wallet.vault

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Device wrapping key backed by the Android Keystore.
 *
 * The key is generated inside the Keystore with setUserAuthenticationRequired(true):
 * it can only be used after a fresh biometric/PIN authentication, and the raw key
 * bytes never leave the Keystore. Wrap/unwrap happen via Cipher inside the Keystore
 * (Vault calls Cipher.doFinal on the authenticated cipher directly, setting its
 * AAD first — see Vault.createWithDeviceCipher / unlockWithDeviceCipher).
 *
 * Usage with BiometricPrompt: obtain the Cipher from [wrapCipher]/[unwrapCipher],
 * pass it to BiometricPrompt.CryptoObject, and after successful authentication
 * hand the authenticated cipher to Vault's device-cipher entry points.
 */
object AndroidKeystoreProvider {
    private const val KEY_ALIAS = "bawa_wallet_vault_device_key"
    // BUGFIX B4b (CORE-017/172): the StrongBox alias. A separate
    // alias (not a same-alias replacement) so an existing TEE key
    // keeps unwrapping the stored blob until a re-seal under the
    // StrongBox key has actually persisted — the prefs marker
    // below is only flipped after that persist succeeds.
    private const val STRONGBOX_ALIAS = "bawa_wallet_vault_device_key_sb"
    private const val KEY_ALIAS_MARKER = "device_key_alias_sb"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val GCM_TAG_BITS = 128

    /** Set by WalletApplication; null in tests (marker reads false). */
    @Volatile
    var prefs: SharedPreferences? = null

    private fun markerStrongBox(): Boolean =
        runCatching { prefs?.getBoolean(KEY_ALIAS_MARKER, false) }.getOrNull() == true

    private fun loadKey(alias: String): SecretKey? {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    /** The key the stored device blob is wrapped under. */
    private fun loadKey(): SecretKey? =
        if (markerStrongBox()) loadKey(STRONGBOX_ALIAS) ?: loadKey(KEY_ALIAS)
        else loadKey(KEY_ALIAS)

    private fun deleteKey(alias: String) {
        runCatching {
            KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(alias)
        }
    }

    /**
     * BUGFIX B4b (CORE-017/172): is the current device key
     * StrongBox-backed? Read from the key's own KeyInfo
     * (security level on API 31+, inside-secure-hardware below);
     * any failure reads false — never claimed without evidence.
     */
    fun isStrongBoxBacked(): Boolean {
        val key = loadKey() ?: return false
        return runCatching {
            val factory = javax.crypto.SecretKeyFactory.getInstance(key.algorithm, KEYSTORE)
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                @Suppress("DEPRECATION") info.isInsideSecureHardware &&
                    markerStrongBox()
            }
        }.getOrDefault(false)
    }

    private fun generateKey(alias: String, strongBox: Boolean): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        // Biometric or device credential, valid for this one cipher use.
        // setUserAuthenticationParameters needs API 30; below that the default
        // (auth required for every key use) already gives per-use behaviour.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            builder.setUserAuthenticationParameters(
                0,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        }
        // BUGFIX B4b (CORE-017/172): StrongBox when asked for and
        // the platform supports it (API 28+); the caller catches
        // StrongBoxUnavailableException and falls back.
        if (strongBox && android.os.Build.VERSION.SDK_INT >= 28) {
            builder.setIsStrongBoxBacked(true)
        }
        val spec = builder.build()
        generator.init(spec)
        return generator.generateKey()
    }

    /**
     * The current device key, creating it on first use.
     * BUGFIX B4b: a NEW key is StrongBox-backed where the device
     * offers StrongBox, with a plain Keystore (TEE/software)
     * fallback when it does not — the fallback is the shipped
     * behaviour, never a failure to create.
     */
    private fun getOrCreateKey(): SecretKey {
        loadKey()?.let { return it }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                val key = generateKey(STRONGBOX_ALIAS, strongBox = true)
                // Error-fix 2026-12-25: commit(), not apply() —
                // the marker must be on disk before anything
                // is wrapped under this key, or process death
                // strands the blob under an unmarked alias.
                runCatching {
                    prefs?.edit()?.putBoolean(KEY_ALIAS_MARKER, true)?.commit()
                }
                return key
            } catch (e: StrongBoxUnavailableException) {
                deleteKey(STRONGBOX_ALIAS)
                // Fall through to the plain Keystore key.
            } catch (e: Exception) {
                // Some OEMs throw a wrapped ProviderException for
                // no-StrongBox; only fall back when no key landed.
                if (loadKey(STRONGBOX_ALIAS) == null) {
                    deleteKey(STRONGBOX_ALIAS)
                } else {
                    throw e
                }
            }
        }
        return generateKey(KEY_ALIAS, strongBox = false)
    }

    /**
     * BUGFIX B4b (CORE-017/172 + OP-DEVICE-CIPHER): the wrap
     * cipher for a device-blob re-seal. When the current key is
     * not StrongBox-backed but the device offers StrongBox, a
     * pending StrongBox key is created under its own alias and
     * the cipher wraps under it; the caller MUST then call
     * [commitStrongBoxMigration] after the re-sealed blob has
     * persisted, or [discardPendingStrongBoxKey] on any failure
     * or cancel. Until commit, unwrapping still uses the old
     * key, so an interrupted migration strands nothing.
     */
    fun wrapCipherForReseal(): Cipher {
        if (!isStrongBoxBacked() && android.os.Build.VERSION.SDK_INT >= 28 &&
            loadKey() != null
        ) {
            try {
                deleteKey(STRONGBOX_ALIAS)
                val key = generateKey(STRONGBOX_ALIAS, strongBox = true)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                return cipher
            } catch (e: Exception) {
                deleteKey(STRONGBOX_ALIAS)
                // No StrongBox: re-seal under the current key.
            }
        }
        return wrapCipher()
    }

    /** After a re-seal under the pending StrongBox key persisted. */
    fun commitStrongBoxMigration() {
        if (loadKey(STRONGBOX_ALIAS) == null) return
        // Error-fix 2026-12-25: the marker commit must land
        // on disk BEFORE the old key is deleted. apply()
        // updates memory immediately (so the old check passed)
        // but flushes asynchronously; process death in between
        // left marker=false with the old key gone and the blob
        // wrapped under the StrongBox alias — device unlock
        // stranded. Only a successful synchronous commit may
        // delete the old key; on failure both keys stay and
        // loadKey() still finds the StrongBox key via the
        // marker-or-fallback read.
        val committed = runCatching {
            prefs?.edit()?.putBoolean(KEY_ALIAS_MARKER, true)?.commit()
        }.getOrNull() == true
        if (committed) deleteKey(KEY_ALIAS)
    }

    /** A re-seal that did not persist: drop the pending key. */
    fun discardPendingStrongBoxKey() {
        if (!markerStrongBox()) deleteKey(STRONGBOX_ALIAS)
    }

    /** Cipher for wrapping the vault data key; hand to BiometricPrompt.CryptoObject. */
    fun wrapCipher(): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher
    }

    /** Cipher for unwrapping; [iv] must be the IV stored alongside the wrapped blob. */
    fun unwrapCipher(iv: ByteArray): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher
    }

    // DL-267: deleteKey() was removed — it had no caller in
    // the tree (the wipe flow never called it), and a future
    // caller reaching for it by name would have assumed a
    // vault-wipe step that does not exist.
}
