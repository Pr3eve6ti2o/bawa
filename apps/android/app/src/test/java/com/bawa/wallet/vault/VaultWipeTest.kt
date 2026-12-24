package com.bawa.wallet.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * VLT-02 (Job 5 Wave 2B): the vault TAKES OWNERSHIP of every password
 * CharArray handed to it and wipes it (zero-fill) on every path out —
 * pre-fix, VaultCrypto.wipe(CharArray) had zero call sites anywhere in
 * the app and the password lingered in the caller's array until GC.
 * Each test below hands over a live array and asserts it is zeroed
 * afterwards, so each fails pre-fix by construction.
 */
class VaultWipeTest {
    private fun tempFile(): File {
        val dir = Files.createTempDirectory("vault-wipe-test").toFile()
        return File(dir, "vault.json")
    }

    private val payload = "test-seed-material-not-a-real-seed".toByteArray()

    private fun assertWiped(chars: CharArray) {
        assertTrue("password array must be zero-filled after the call", chars.all { it == '\u0000' })
    }

    @Test
    fun createWipesPasswordArray() {
        val f = tempFile()
        val pw = "pw123456".toCharArray()
        Vault.create(f, pw, payload, deviceKey = null).lock()
        assertWiped(pw)
    }

    @Test
    fun createWithDeviceCipherWipesPasswordArrayAndStillUnlocks() {
        val f = tempFile()
        val deviceKey = SecretKeySpec(VaultCrypto.randomBytes(32), "AES")
        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, deviceKey)
        val pw = "pw123456".toCharArray()
        Vault.createWithDeviceCipher(f, pw, payload, wrapCipher).lock()
        assertWiped(pw)

        val loaded = Vault.load(f)
        val iv = loaded.deviceWrapIv()
        assertNotNull(iv)
        val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        unwrapCipher.init(Cipher.DECRYPT_MODE, deviceKey, GCMParameterSpec(128, iv))
        assertTrue(loaded.unlockWithDeviceCipher(unwrapCipher))
        loaded.withPayload { assertArrayEquals(payload, it) }
    }

    @Test
    fun unlockWipesPasswordArrayOnSuccess() {
        val f = tempFile()
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null).lock()
        val loaded = Vault.load(f)
        val pw = "pw123456".toCharArray()
        assertTrue(loaded.unlockWithPassword(pw))
        assertWiped(pw)
    }

    @Test
    fun unlockWipesPasswordArrayOnFailure() {
        val f = tempFile()
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null).lock()
        val loaded = Vault.load(f)
        val pw = "wrong-password".toCharArray()
        assertFalse(loaded.unlockWithPassword(pw))
        assertFalse(loaded.isUnlocked)
        assertWiped(pw)
    }

    @Test
    fun verifyPasswordWipesArrayOnSuccessAndFailure() {
        val f = tempFile()
        val v = Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null)
        val good = "pw123456".toCharArray()
        assertTrue(v.verifyPassword(good))
        assertWiped(good)
        val bad = "not-the-password".toCharArray()
        assertFalse(v.verifyPassword(bad))
        assertWiped(bad)
    }

    @Test
    fun changePasswordWipesNewPasswordArray() {
        val f = tempFile()
        val v = Vault.create(f, "old-password".toCharArray(), payload, deviceKey = null)
        val newPw = "new-password".toCharArray()
        v.changePassword(newPw)
        assertWiped(newPw)
        v.lock()
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword("new-password".toCharArray()))
    }

    @Test
    fun wipeCharArrayZeroFills() {
        val chars = "a-secret".toCharArray()
        VaultCrypto.wipe(chars)
        assertWiped(chars)
    }
}
