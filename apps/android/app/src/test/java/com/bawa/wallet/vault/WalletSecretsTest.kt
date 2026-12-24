package com.bawa.wallet.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** AUD-039: the payload fallback is for legacy wallets only. */
class WalletSecretsTest {

    @Test
    fun bareMnemonicPayloadStillParsesAsLegacy() {
        val legacy = "abandon abandon abandon".toByteArray(Charsets.UTF_8)
        assertEquals("abandon abandon abandon", WalletSecrets.fromPayload(legacy).mnemonic)
    }

    @Test
    fun currentFormatRoundTrips() {
        val secrets = WalletSecrets(
            "word ".repeat(24).trim(),
            mapOf("legacy_project_id" to "key"),
        )
        val parsed = WalletSecrets.fromPayload(secrets.toPayload())
        assertEquals(secrets.mnemonic, parsed.mnemonic)
        assertEquals(emptyMap<String, String>(), parsed.apiKeys) // nothing consumed: migrated out
    }

    @Test
    fun originRoundTrips() {
        // PR-1: the origin record is part of the payload —
        // it survives the same round trip as the keys map.
        val imported = WalletSecrets("word ".repeat(24).trim(), origin = WalletOrigin.IMPORTED)
        assertEquals(WalletOrigin.IMPORTED, WalletSecrets.fromPayload(imported.toPayload()).origin)
        val created = WalletSecrets("word ".repeat(24).trim(), origin = WalletOrigin.CREATED)
        assertEquals(WalletOrigin.CREATED, WalletSecrets.fromPayload(created.toPayload()).origin)
    }

    @Test
    fun payloadWrittenBeforeOriginParsesAsUnknown() {
        // A current-format payload from before PR-1 has no
        // origin field: it parses, and the origin is null —
        // unknown, never guessed.
        val legacyJson = "{\"mnemonic\":\"abandon abandon abandon\",\"apiKeys\":{}}"
            .toByteArray(Charsets.UTF_8)
        val parsed = WalletSecrets.fromPayload(legacyJson)
        assertEquals("abandon abandon abandon", parsed.mnemonic)
        assertEquals(null, parsed.origin)
    }

    @Test
    fun backupStateRoundTrips() {
        // Q1: the backup record is part of the payload — it
        // survives the same round trip as the origin.
        val deferred = WalletSecrets(
            "word ".repeat(24).trim(),
            origin = WalletOrigin.CREATED,
            backupState = WalletBackupState.DEFERRED,
        )
        assertEquals(
            WalletBackupState.DEFERRED,
            WalletSecrets.fromPayload(deferred.toPayload()).backupState,
        )
        val verified = deferred.copy(backupState = WalletBackupState.VERIFIED)
        assertEquals(
            WalletBackupState.VERIFIED,
            WalletSecrets.fromPayload(verified.toPayload()).backupState,
        )
    }

    @Test
    fun emptyPayloadIsRefused() {
        // DL-274: an empty payload used to become a wallet
        // whose mnemonic was the empty string.
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            WalletSecrets.fromPayload(ByteArray(0))
        }
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            WalletSecrets.fromPayload("   ".toByteArray())
        }
    }

    @Test
    fun payloadWrittenBeforeBackupRecordParsesAsNoRecord() {
        // A payload from after PR-1 but before Q1 has an
        // origin and no backupState: it parses, and the
        // record is null — readers fall back to the origin
        // reading, never a guessed state.
        val legacyJson =
            "{\"mnemonic\":\"abandon abandon abandon\",\"apiKeys\":{},\"origin\":\"CREATED\"}"
                .toByteArray(Charsets.UTF_8)
        val parsed = WalletSecrets.fromPayload(legacyJson)
        assertEquals(WalletOrigin.CREATED, parsed.origin)
        assertEquals(null, parsed.backupState)
    }

    @Test
    fun recordedBackupStateDerivation() {
        // The creation record, all four cells: postponement
        // is a create-path act — an import writes no record
        // whichever way its journey went.
        assertEquals(
            WalletBackupState.VERIFIED,
            recordedBackupState(WalletOrigin.CREATED, backupDeferred = false),
        )
        assertEquals(
            WalletBackupState.DEFERRED,
            recordedBackupState(WalletOrigin.CREATED, backupDeferred = true),
        )
        assertEquals(null, recordedBackupState(WalletOrigin.IMPORTED, backupDeferred = false))
        assertEquals(null, recordedBackupState(WalletOrigin.IMPORTED, backupDeferred = true))
    }

    @Test
    fun corruptJsonShapedPayloadFailsLoudly() {
        // A payload that opens as JSON but does not decode is
        // corruption — it must NOT be treated as a mnemonic
        // (which would silently derive a different wallet).
        val corrupt = "{\"mnemonic\": 42, \"apiKeys\": {}}".toByteArray(Charsets.UTF_8)
        try {
            WalletSecrets.fromPayload(corrupt)
            fail("a corrupt current-format payload must throw")
        } catch (expected: IllegalStateException) {
            // refused loudly, as required
        }
    }

    @Test
    fun oldVaultWithUnusedKeysLoadsAndMigratesThemOut() {
        // BUGFIX B1 (CORE-054/059/159): a vault written when
        // Settings stored generic keys must still load; every
        // stored entry is now unused (including the old
        // dapp-pairing project ID) and is dropped, and the
        // re-serialised payload no longer carries any of the
        // dropped secrets.
        val old = ("{\"mnemonic\":\"abandon abandon abandon\",\"apiKeys\":" +
            "{\"CoinGecko\":\"cg-secret\",\"Etherscan\":\"es-secret\"," +
            "\"legacy_project_id\":\"legacy-id\"}}")
            .toByteArray(Charsets.UTF_8)
        val parsed = WalletSecrets.fromPayload(old)
        assertEquals("abandon abandon abandon", parsed.mnemonic)
        assertEquals(emptyMap<String, String>(), parsed.apiKeys)
        val rewritten = String(parsed.toPayload(), Charsets.UTF_8)
        assertEquals(false, rewritten.contains("cg-secret"))
        assertEquals(false, rewritten.contains("es-secret"))
        assertEquals(false, rewritten.contains("legacy-id"))
    }

    @Test
    fun consumedOnlyKeepsExactlyTheConsumedSetWhichIsEmpty() {
        assertEquals(
            emptySet<String>(),
            WalletSecrets.CONSUMED_API_KEYS,
        )
        assertEquals(
            emptyMap<String, String>(),
            WalletSecrets.consumedOnly(mapOf("CoinGecko" to "x", "anything" to "y")),
        )
    }
}
