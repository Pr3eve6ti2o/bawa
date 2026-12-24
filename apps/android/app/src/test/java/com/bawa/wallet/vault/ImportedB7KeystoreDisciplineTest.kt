package com.bawa.wallet.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Base64

/**
 * IMPORTEDB7/A1 — keystore format discipline (format v2).
 *
 * The v1 fixture below is built from scratch with VaultCrypto and
 * HARDCODED v1 AAD strings — it never calls Vault.create, so it
 * proves what the pre-change code wrote still opens under the new
 * code. The fixture retains the data key it generated, so each test
 * can prove directly which AAD version a stored blob opens under
 * (open with v2 AAD / v1 AAD), not just that unlock returns true.
 *
 * Exit gate: a migration that strands an existing vault is a
 * FAILURE — [v1FixtureLoadsUnlocksAndMigratesToV3] and
 * [failedMigrationLeavesV1VaultIntactAndUsable] are the proofs.
 */
class ImportedB7KeystoreDisciplineTest {

    // Hardcoded v1 AADs — the fixture pins the old format
    // independently of Vault's own constants.
    private val aadPwV1 = "bawa-vault/pw-wrap/v1".toByteArray()
    private val aadDevV1 = "bawa-vault/dev-wrap/v1".toByteArray()
    private val aadPayloadV1 = "bawa-vault/payload/v1".toByteArray()
    private val aadPwV3 = "bawa-vault/pw-wrap/v3".toByteArray()
    private val aadDevV3 = "bawa-vault/dev-wrap/v3".toByteArray()
    private val aadPayloadV3 = "bawa-vault/payload/v3".toByteArray()

    private val b64e = Base64.getEncoder()
    private val b64d = Base64.getDecoder()
    private val payload = "test-seed-material-not-a-real-seed".toByteArray()
    private val password = "pw123456"

    private data class V1Fixture(
        val file: File,
        val dk: ByteArray,
        val deviceKey: ByteArray?,
        val salt: ByteArray,
    )

    /**
     * Builds a vault file exactly as the pre-change code wrote
     * it: version 1, six known fields, every blob sealed under
     * a v1 AAD. Never calls Vault.create.
     */
    private fun buildV1Fixture(withDeviceKey: Boolean): V1Fixture {
        val dir = Files.createTempDirectory("vault-b7-test").toFile()
        val file = File(dir, "vault.json")
        val salt = VaultCrypto.newSalt()
        val dk = VaultCrypto.newDataKey()
        val pwKey = VaultCrypto.derivePasswordKey(
            password.toCharArray(), salt, VaultCrypto.PBKDF2_ITERATIONS,
        )
        val deviceKey = if (withDeviceKey) VaultCrypto.randomBytes(32) else null
        try {
            val deviceField = deviceKey?.let {
                "\"${b64e.encodeToString(VaultCrypto.seal(it, dk, aadDevV1))}\""
            } ?: "null"
            val text = "{" +
                "\"version\":1," +
                "\"saltB64\":\"${b64e.encodeToString(salt)}\"," +
                "\"iterations\":${VaultCrypto.PBKDF2_ITERATIONS}," +
                "\"passwordWrappedDkB64\":\"${b64e.encodeToString(VaultCrypto.seal(pwKey, dk, aadPwV1))}\"," +
                "\"deviceWrappedDkB64\":$deviceField," +
                "\"payloadCipherB64\":\"${b64e.encodeToString(VaultCrypto.seal(dk, payload, aadPayloadV1))}\"" +
                "}"
            file.writeText(text)
            return V1Fixture(file, dk, deviceKey, salt)
        } finally {
            VaultCrypto.wipe(pwKey)
        }
    }

    private fun stringField(f: File, field: String): String {
        val m = Regex("\"$field\":\"([^\"]*)\"").find(f.readText())
        assertTrue("field $field present in record", m != null)
        return m!!.groupValues[1]
    }

    private fun intField(f: File, field: String): Int {
        val m = Regex("\"$field\":(-?\\d+)").find(f.readText())
        assertTrue("field $field present in record", m != null)
        return m!!.groupValues[1].toInt()
    }

    private fun rewriteIntField(f: File, field: String, newValue: Int) {
        val text = f.readText()
        val replaced = Regex("\"$field\":-?\\d+").replace(text, "\"$field\":$newValue")
        assertTrue("field $field rewritten", replaced != text)
        f.writeText(replaced)
    }

    /** Opens a stored blob with one explicit AAD; null when it does not open under that AAD. */
    private fun openBlob(key: ByteArray, blobB64: String, aad: ByteArray): ByteArray? =
        try {
            VaultCrypto.open(key, b64d.decode(blobB64), aad)
        } catch (e: Exception) {
            null
        }

    private fun derivePwKey(f: File, pw: String): ByteArray {
        val salt = b64d.decode(stringField(f, "saltB64"))
        // CMP-16: migrated/new records derive via Argon2id
        // with their stored parameters; the v1 fixture via PBKDF2.
        return if (f.readText().contains("\"kdf\":\"argon2id\"")) {
            VaultCrypto.deriveArgon2idKey(
                pw.toCharArray(), salt,
                VaultCrypto.Argon2Params(
                    intField(f, "argonMemoryKiB"),
                    intField(f, "argonIterations"),
                    intField(f, "argonParallelism"),
                ),
            )
        } else {
            VaultCrypto.derivePasswordKey(pw.toCharArray(), salt, intField(f, "iterations"))
        }
    }

    @Test
    fun sizeCapAndVersionConstantsArePinned() {
        assertEquals(1_048_576L, Vault.MAX_VAULT_FILE_BYTES)
        assertEquals(3, Vault.CURRENT_FORMAT_VERSION)
        assertEquals(1, Vault.LEGACY_FORMAT_VERSION)
    }

    @Test
    fun v1FixtureLoadsUnlocksAndMigratesToV3() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        assertTrue(f.readText().contains("\"version\":1"))

        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.withPayload { assertArrayEquals(payload, it) }

        // The unlock migrated the record: version 2 on disk,
        // and each blob now opens under the v2 AAD only.
        assertTrue(f.readText().contains("\"version\":3"))
        val pwKey = derivePwKey(f, password)
        try {
            val pwBlob = stringField(f, "passwordWrappedDkB64")
            assertArrayEquals(fixture.dk, openBlob(pwKey, pwBlob, aadPwV3))
            assertEquals(null, openBlob(pwKey, pwBlob, aadPwV1))
            val payloadBlob = stringField(f, "payloadCipherB64")
            assertArrayEquals(payload, openBlob(fixture.dk, payloadBlob, aadPayloadV3))
            assertEquals(null, openBlob(fixture.dk, payloadBlob, aadPayloadV1))
        } finally {
            VaultCrypto.wipe(pwKey)
        }

        // Re-unlock from a fresh load, and the wrong password
        // still fails.
        loaded.lock()
        val reloaded = Vault.load(f)
        assertFalse(reloaded.unlockWithPassword("wrong-password".toCharArray()))
        assertTrue(reloaded.unlockWithPassword(password.toCharArray()))
        reloaded.withPayload { assertArrayEquals(payload, it) }
    }

    @Test
    fun unknownFieldIsRejected() {
        val f = buildV1Fixture(withDeviceKey = false).file
        val text = f.readText()
        f.writeText(text.dropLast(1) + ",\"attacker\":true}")
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun unknownVersionIsRejected() {
        for (badVersion in listOf(0, 4, 99)) {
            val f = buildV1Fixture(withDeviceKey = false).file
            f.writeText(f.readText().replace("\"version\":1", "\"version\":$badVersion"))
            assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
        }
    }

    @Test
    fun oversizeFileIsRejectedBeforeParsing() {
        val f = buildV1Fixture(withDeviceKey = false).file
        val text = f.readText()
        // Exactly at the 1 MiB cap (trailing spaces are valid
        // JSON whitespace): loads fine.
        val exact = text + " ".repeat(1_048_576 - text.toByteArray(Charsets.UTF_8).size)
        f.writeText(exact)
        assertEquals(1_048_576L, f.length())
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.lock()
        // One byte over the cap: refused before any parse.
        f.writeText(exact + " ")
        assertEquals(1_048_577L, f.length())
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun v1DeviceWrapMigratesOnDeviceKeyUnlock() {
        val fixture = buildV1Fixture(withDeviceKey = true)
        val f = fixture.file
        val deviceKey = fixture.deviceKey!!

        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithDeviceKey(deviceKey))
        loaded.withPayload { assertArrayEquals(payload, it) }

        // The device wrap AND the payload migrated to v2; the
        // password wrap was NOT touched on this path (no
        // password was available) — it stays v1 until the
        // password path migrates it.
        assertTrue(f.readText().contains("\"version\":3"))
        val devBlob = stringField(f, "deviceWrappedDkB64")
        assertArrayEquals(fixture.dk, openBlob(deviceKey, devBlob, aadDevV3))
        assertEquals(null, openBlob(deviceKey, devBlob, aadDevV1))
        val payloadBlob = stringField(f, "payloadCipherB64")
        assertArrayEquals(payload, openBlob(fixture.dk, payloadBlob, aadPayloadV3))
        assertEquals(null, openBlob(fixture.dk, payloadBlob, aadPayloadV1))
        val pwKey = derivePwKey(f, password)
        try {
            val pwBlob = stringField(f, "passwordWrappedDkB64")
            assertArrayEquals(fixture.dk, openBlob(pwKey, pwBlob, aadPwV1))
            assertEquals(null, openBlob(pwKey, pwBlob, aadPwV3))
        } finally {
            VaultCrypto.wipe(pwKey)
        }

        // The still-v1 password wrap keeps working via the
        // fallback — and that unlock migrates it to v2.
        loaded.lock()
        val reloaded = Vault.load(f)
        assertTrue(reloaded.unlockWithPassword(password.toCharArray()))
        reloaded.withPayload { assertArrayEquals(payload, it) }
        val pwKey2 = derivePwKey(f, password)
        try {
            val pwBlob2 = stringField(f, "passwordWrappedDkB64")
            assertArrayEquals(fixture.dk, openBlob(pwKey2, pwBlob2, aadPwV3))
            assertEquals(null, openBlob(pwKey2, pwBlob2, aadPwV1))
        } finally {
            VaultCrypto.wipe(pwKey2)
        }
    }

    @Test
    fun wrongPasswordFailsUnderBothAadsAndChangesNothing() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val before = f.readBytes()
        val loaded = Vault.load(f)
        assertFalse(loaded.unlockWithPassword("wrong-password".toCharArray()))
        assertFalse(loaded.isUnlocked)
        assertArrayEquals(before, f.readBytes())
        assertTrue(f.readText().contains("\"version\":1"))
    }

    @Test
    fun verifyPasswordTriesBothAadsWithoutMigrating() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val before = f.readBytes()
        val loaded = Vault.load(f)
        assertTrue(loaded.verifyPassword(password.toCharArray()))
        assertFalse(loaded.isUnlocked)
        // A read-only check must never mutate the record.
        assertArrayEquals(before, f.readBytes())
        assertTrue(f.readText().contains("\"version\":1"))
    }

    @Test
    fun tamperedIterationsFailClosedAfterMigration() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.lock()
        // Flip the iteration count to a different in-bounds
        // value: the KDF derives a different key, so the open
        // fails under BOTH AADs.
        rewriteIntField(f, "argonIterations", VaultCrypto.ARGON2_ITERATIONS + 1)
        val reloaded = Vault.load(f)
        assertFalse(reloaded.unlockWithPassword(password.toCharArray()))
        assertFalse(reloaded.isUnlocked)
        assertFalse(reloaded.verifyPassword(password.toCharArray()))
    }

    @Test
    fun tamperedVersionToUnknownFailsClosed() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.lock()
        rewriteIntField(f, "version", 99)
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun versionDowngradeBetweenKnownVersionsDoesNotStrand() {
        // IMPORTEDB7's "version flipped fails closed" holds for a
        // flip to an UNKNOWN version (above) and for the
        // iterations flip (above). A flip between the two KNOWN
        // versions is survivable BY DESIGN: the per-slot
        // v2-then-v1 fallback is the anti-stranding guarantee,
        // so a downgraded version field still unlocks.
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.lock()
        rewriteIntField(f, "version", 1)
        // CMP-16: an Argon2id record claiming v1 is
        // inconsistent (kdf/version must agree) and fails
        // closed at load — a downgrade cannot strand or
        // silently weaken the vault.
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun failedMigrationLeavesV1VaultIntactAndUsable() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val dir = f.parentFile
        val before = f.readBytes()
        try {
            // Read-only directory: the migration's persist
            // cannot create its tmp file, so it must fail —
            // and the v1 vault must stay intact and usable.
            assertTrue(dir.setWritable(false, false))
            val loaded = Vault.load(f)
            assertTrue(loaded.unlockWithPassword(password.toCharArray()))
            loaded.withPayload { assertArrayEquals(payload, it) }
            assertArrayEquals(before, f.readBytes())
            assertTrue(f.readText().contains("\"version\":1"))
            loaded.lock()
        } finally {
            dir.setWritable(true, false)
        }
        // Writable again: the vault still unlocks, and the
        // migration now completes.
        val reloaded = Vault.load(f)
        assertTrue(reloaded.unlockWithPassword(password.toCharArray()))
        reloaded.withPayload { assertArrayEquals(payload, it) }
        assertTrue(f.readText().contains("\"version\":3"))
        assertNotEquals(before.toList(), f.readBytes().toList())
    }

    @Test
    fun changePasswordAndStorePayloadOnMigratedVaultWriteV3Only() {
        val fixture = buildV1Fixture(withDeviceKey = false)
        val f = fixture.file
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword(password.toCharArray()))
        loaded.changePassword("new-password".toCharArray())
        val newPayload = "replacement-seed-material".toByteArray()
        loaded.storePayload(newPayload)
        loaded.lock()

        // changePassword re-wrapped the SAME data key: the new
        // password opens the wrap under the v2 AAD only, and
        // the stored payload opens under the v2 AAD only.
        val pwKey = derivePwKey(f, "new-password")
        try {
            val pwBlob = stringField(f, "passwordWrappedDkB64")
            assertArrayEquals(fixture.dk, openBlob(pwKey, pwBlob, aadPwV3))
            assertEquals(null, openBlob(pwKey, pwBlob, aadPwV1))
        } finally {
            VaultCrypto.wipe(pwKey)
        }
        val payloadBlob = stringField(f, "payloadCipherB64")
        assertArrayEquals(newPayload, openBlob(fixture.dk, payloadBlob, aadPayloadV3))
        assertEquals(null, openBlob(fixture.dk, payloadBlob, aadPayloadV1))

        val reloaded = Vault.load(f)
        assertFalse(reloaded.unlockWithPassword(password.toCharArray()))
        assertTrue(reloaded.unlockWithPassword("new-password".toCharArray()))
        reloaded.withPayload { assertArrayEquals(newPayload, it) }
    }

    @Test
    fun newWritesAreV3Argon2id() {
        val dir = Files.createTempDirectory("vault-b7-test").toFile()
        val f = File(dir, "vault.json")
        Vault.create(f, password.toCharArray(), payload, deviceKey = null).lock()
        assertTrue(f.readText().contains("\"version\":3"))
        val pwKey = derivePwKey(f, password)
        try {
            val pwBlob = stringField(f, "passwordWrappedDkB64")
            val openedV3 = openBlob(pwKey, pwBlob, aadPwV3)
            assertTrue(openedV3 != null && openedV3.size == 32)
            assertEquals(null, openBlob(pwKey, pwBlob, aadPwV1))
        } finally {
            VaultCrypto.wipe(pwKey)
        }
    }
}
