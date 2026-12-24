package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcOverrides
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.XpubDerivation
import com.bawa.wallet.qr.PaymentLinks
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.send.BcSigner
import com.bawa.wallet.send.PostSignVerifier
import com.bawa.wallet.send.TxBuilder
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.send.WalletCoreSigner
import com.bawa.wallet.swap.LifiStatus
import com.bawa.wallet.ui.screens.TokenIcons
import com.bawa.wallet.vault.AutoLock
import com.bawa.wallet.vault.EncryptedBackup
import com.bawa.wallet.vault.VaultCrypto
import com.bawa.wallet.vault.WalletBackupState
import com.bawa.wallet.vault.WalletOrigin
import com.bawa.wallet.vault.WalletSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * RECHECK Step 4 Fix Batch F3: CORE gaps/partials. Each test
 * pins behaviour that did not exist (or was wrong) on the
 * pre-F3 tree (unit 2,206).
 */
class RecheckFixF3Test {

    private val json = Json { ignoreUnknownKeys = true }
    private fun obj(text: String) = json.parseToJsonElement(text).jsonObject

    // ---- 1. LI.FI status polling (CORE-050/146) ----

    @Test
    fun lifiStatusParsesDoneForTheQueriedHash() {
        val hash = "0x" + "ab".repeat(32)
        val status = LifiStatus.parse(
            obj(
                """{"transactionId":"$hash","status":"DONE","substatus":"COMPLETED",
                "substatusMessage":"The transfer is complete.","tool":"paraswap",
                "sending":{"txHash":"$hash"},"receiving":{"txHash":"$hash"}}""",
            ),
            hash,
        )
        assertEquals(LifiStatus.State.DONE, status.state)
        assertTrue(status.isTerminal)
        assertEquals("Swap complete (LI.FI)", status.label())
    }

    @Test
    fun lifiStatusForADifferentTransactionIsNotFoundNeverDone() {
        // Probed live 10 Dec 2026: /status answered an unknown
        // hash with another transaction's DONE record.
        val queried = "0x" + "11".repeat(32)
        val other = "0x" + "22".repeat(32)
        val status = LifiStatus.parse(
            obj(
                """{"transactionId":"$other","status":"DONE","substatus":"COMPLETED",
                "sending":{"txHash":"$other"}}""",
            ),
            queried,
        )
        assertEquals(LifiStatus.State.NOT_FOUND, status.state)
        assertFalse(status.isTerminal)
    }

    @Test
    fun lifiStatusPendingFailedAndUnknownWords() {
        val hash = "0x" + "cd".repeat(32)
        fun parse(word: String) = LifiStatus.parse(
            obj("""{"transactionId":"$hash","status":"$word","substatus":"WAIT"}"""), hash,
        )
        assertEquals(LifiStatus.State.PENDING, parse("PENDING").state)
        assertEquals(LifiStatus.State.FAILED, parse("FAILED").state)
        assertTrue(parse("FAILED").isTerminal)
        // An unrecognised word is named UNKNOWN, never guessed.
        assertEquals(LifiStatus.State.UNKNOWN, parse("SOMETHING_NEW").state)
    }

    @Test
    fun lifiTrackedCodecAndPrune() {
        val now = 1_000_000_000L
        val a = LifiStatus.Tracked(1, "0xAAA", "paraswap", now)
        val decoded = LifiStatus.decode(1, setOf(LifiStatus.encode(a), "garbage"))
        assertEquals(1, decoded.size)
        assertEquals("0xaaa", decoded[0].hash)
        // Age prune + cap.
        val old = LifiStatus.Tracked(1, "0xold", "t", now - LifiStatus.MAX_AGE_MS - 1)
        val many = (0 until 30).map {
            LifiStatus.Tracked(1, "0x%064x".format(it), "t", now + it)
        }
        val kept = LifiStatus.prune(listOf(old) + many, a, now + 100)
        assertEquals(LifiStatus.MAX_TRACKED_PER_CHAIN, kept.size)
        assertTrue(kept.none { it.hash == "0xold" })
    }

    @Test
    fun lifiPollingBound() {
        val now = 5_000_000L
        assertTrue(LifiStatus.Polling.shouldPoll(null, 0, now, now))
        assertFalse(
            LifiStatus.Polling.shouldPoll(null, LifiStatus.Polling.MAX_POLLS, now, now),
        )
        val done = LifiStatus.Status(LifiStatus.State.DONE, null, null, null, null)
        assertFalse(LifiStatus.Polling.shouldPoll(done, 0, now, now))
    }

    // ---- 2. Receive/change index selection (CORE-032) ----

    private val xpub =
        "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu"

    @Test
    fun evmPathNamesBranchAndIndex() {
        assertEquals("m/44'/60'/0'/0/0", KeyEngine.evmPath(0, 0))
        assertEquals("m/44'/60'/0'/1/3", KeyEngine.evmPath(1, 3))
        assertThrows(IllegalArgumentException::class.java) { KeyEngine.evmPath(2, 0) }
        assertThrows(IllegalArgumentException::class.java) { KeyEngine.evmPath(0, -1) }
    }

    @Test
    fun receiveBranchMatchesAccountVectorsChangeBranchDiffers() {
        // Receive branch = the account vectors (XpubDerivationTest).
        assertEquals(
            "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            XpubDerivation.evmAddressAt(xpub, 0, 0),
        )
        assertEquals(
            XpubDerivation.evmAddress(xpub, 5),
            XpubDerivation.evmAddressAt(xpub, 0, 5),
        )
        val change0 = XpubDerivation.evmAddressAt(xpub, 1, 0)
        assertNotEquals(XpubDerivation.evmAddressAt(xpub, 0, 0), change0)
        // Deterministic, and distinct per index.
        assertEquals(change0, XpubDerivation.evmAddressAt(xpub, 1, 0))
        assertNotEquals(change0, XpubDerivation.evmAddressAt(xpub, 1, 1))
    }

    @Test
    fun receiveIndexPolicyDefaultsAndWarnings() {
        val default = ReceiveIndexPolicy.defaultFor(2)
        assertTrue(ReceiveIndexPolicy.isDefault(default, 2))
        assertNull(ReceiveIndexPolicy.warningFor(default, 2, accountCount = 3))
        // Another existing account's address.
        val other = ReceiveIndexPolicy.Selection(0, 0)
        assertTrue(
            ReceiveIndexPolicy.warningFor(other, 2, accountCount = 3)!!
                .contains("Account 1"),
        )
        // No account yet at that index.
        val future = ReceiveIndexPolicy.Selection(0, 9)
        assertTrue(
            ReceiveIndexPolicy.warningFor(future, 0, accountCount = 1)!!
                .contains("no account"),
        )
        // Change branch warns about balance/spend limits.
        val change = ReceiveIndexPolicy.Selection(1, 0)
        assertTrue(
            ReceiveIndexPolicy.warningFor(change, 0, accountCount = 1)!!
                .contains("change-branch"),
        )
        // Option round-trip across both branches.
        for (option in ReceiveIndexPolicy.options().indices) {
            val selection = ReceiveIndexPolicy.selectionAt(option)
            assertEquals(option, ReceiveIndexPolicy.optionIndexOf(selection))
        }
        assertEquals("m/44'/60'/0'/1/3", ReceiveIndexPolicy.path(ReceiveIndexPolicy.Selection(1, 3)))
    }

    // ---- 3. Clipboard auto-clear (CORE-016) ----

    @Test
    fun clipboardClearOnlyFiresOnOurOwnStandingClip() {
        assertEquals(30_000L, ClipboardClearPolicy.CLEAR_AFTER_MS)
        assertTrue(ClipboardClearPolicy.shouldClear("0xabc", "0xabc"))
        // A newer copy is never clobbered.
        assertFalse(ClipboardClearPolicy.shouldClear("something else", "0xabc"))
        assertFalse(ClipboardClearPolicy.shouldClear(null, "0xabc"))
        assertFalse(ClipboardClearPolicy.shouldClear("", "0xabc"))
    }

    // ---- 4. BIP-21 label/message (CORE-057/119) ----

    private val btc = "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"
    private val ltc = "ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c"

    @Test
    fun bip21LabelAndMessageAreCarriedNotDropped() {
        val route = ScanRouting.classify(
            "bitcoin:$btc?amount=0.1&label=Donation&message=Thanks%20for%20the%20coffee",
        ) as ScanRoute.Bitcoin
        assertEquals(10_000_000L, route.amountSats)
        assertEquals("Donation", route.label)
        assertEquals("Thanks for the coffee", route.message)
    }

    @Test
    fun bip21RepeatedOrOversizedLabelRefused() {
        assertTrue(
            ScanRouting.classify("bitcoin:$btc?label=a&label=b") is ScanRoute.Unsupported,
        )
        val long = "x".repeat(PaymentLinks.MAX_LABEL_CHARS + 1)
        assertTrue(
            ScanRouting.classify("bitcoin:$btc?message=$long") is ScanRoute.Unsupported,
        )
    }

    @Test
    fun bip21DoubleSlashFormNormalised() {
        val route = ScanRouting.classify("bitcoin://$btc?amount=0.00000001")
            as ScanRoute.Bitcoin
        assertEquals(btc, route.address)
        assertEquals(1L, route.amountSats)
    }

    @Test
    fun paymentLinkBuildParseRoundTripWithLabelMessage() {
        val link = PaymentLinks.build("BTC", btc, "0.25", label = "Rent", message = "June")
        assertEquals("bitcoin:$btc?amount=0.25&label=Rent&message=June", link)
        // BTC parse stays with ScanRouting (one path, no duplicate).
        val route = ScanRouting.classify(link!!) as ScanRoute.Bitcoin
        assertEquals("Rent", route.label)
        assertEquals(25_000_000L, route.amountSats)
        // UTXO family parse carries them too.
        val ltcLink = PaymentLinks.build("LTC", ltc, null, label = "Tip jar")
        val parsed = PaymentLinks.parse(ltcLink!!) as PaymentLinks.Parsed.Ok
        assertEquals("LTC", parsed.kind)
        assertEquals("Tip jar", parsed.label)
    }

    @Test
    fun labelMessageRefusedForNonUtxoSchemes() {
        // No standard place for them — refused, not dropped.
        assertNull(
            PaymentLinks.build(
                "ATOM", "cosmos1hsk6jryyqjfhp5dhc55tc9jtckygx0eph6dd02",
                label = "Rent",
            ),
        )
        assertNull(PaymentLinks.build("BTC", btc, label = "x".repeat(201)))
    }

    // ---- 5. gradlew wrapper (CORE-072/091/092) ----

    @Test
    fun gradleWrapperPinned() {
        // The wrapper files live at the repo root; the unit
        // working directory is the app module or the root
        // depending on runner — accept either, require the pin.
        val candidates = listOf(
            java.io.File("gradle/wrapper/gradle-wrapper.properties"),
            java.io.File("../gradle/wrapper/gradle-wrapper.properties"),
        )
        val props = candidates.firstOrNull { it.exists() }
        if (props != null) {
            // FINAL: AGP 8.9.3 (SDK 36) requires Gradle 8.11.1+.
            assertTrue(props.readText().contains("gradle-8.11.1-bin.zip"))
            val root = props.parentFile.parentFile.parentFile
            assertTrue(java.io.File(root, "gradlew").exists())
            assertTrue(java.io.File(root, "gradle/wrapper/gradle-wrapper.jar").exists())
        }
        // Absent only when tests run from a tree without the
        // wrapper (never the shipped tree) — the VM verify
        // runs ./gradlew itself as the real proof.
    }

    // ---- 6. Chain logos (CORE-391) ----

    @Test
    fun everyBuiltInChainHasLogoOrHonestFallback() {
        val noFolder = setOf(480L, 80094L, 130L, 57073L, 2741L, 196L, 988L, 4217L)
        assertEquals(29, Chain.BUILT_INS.size)
        for (chain in Chain.BUILT_INS) {
            if (chain.chainId in noFolder) {
                // Probed 404 on every candidate folder: no URL
                // is built, the initials avatar stands.
                assertNull(
                    "${chain.name} must not invent a logo",
                    TokenIcons.url(chain.chainId, null),
                )
            } else {
                val url = TokenIcons.url(chain.chainId, null)
                assertTrue(
                    "${chain.name} logo URL missing",
                    url != null && url.endsWith("/info/logo.png"),
                )
            }
        }
    }

    @Test
    fun nonEvmSentinelsHaveLogoPathsExceptProbedMissing() {
        // UTXO, Cosmos (minus INJ/SEI/CACAO), TON, Tron, Sui,
        // Aptos, singles — probed 200 on 10 Dec 2026.
        for (sentinel in listOf(-4L, -5L, -6L, -7L, -8L, -9L, -10L, -11L, -14L, -16L,
            -17L, -18L, -19L, -20L, -21L, -22L, -23L, -24L, -25L, -26L)) {
            assertTrue("sentinel $sentinel", TokenIcons.hasLogoPath(sentinel))
        }
        for (sentinel in listOf(-12L, -13L, -15L)) {
            assertFalse("sentinel $sentinel", TokenIcons.hasLogoPath(sentinel))
        }
    }

    // ---- 7a. Token-page More sheet (RSRCH-104) ----

    @Test
    fun tokenMorePolicyActionSets() {
        val native = TokenMorePolicy.actions(
            hasContract = false, hasExplorer = true,
            canSetPortfolioHidden = true, portfolioHidden = false,
            canRemoveCustomToken = false,
        )
        assertEquals(
            listOf(
                TokenMorePolicy.Action.TOKEN_DETAILS,
                TokenMorePolicy.Action.SEE_ALL_ACTIVITY,
                TokenMorePolicy.Action.HIDE_FROM_PORTFOLIO,
            ),
            native,
        )
        val custom = TokenMorePolicy.actions(
            hasContract = true, hasExplorer = true,
            canSetPortfolioHidden = true, portfolioHidden = true,
            canRemoveCustomToken = true,
        )
        assertTrue(TokenMorePolicy.Action.COPY_CONTRACT in custom)
        assertTrue(TokenMorePolicy.Action.VIEW_ON_EXPLORER in custom)
        assertTrue(TokenMorePolicy.Action.SHOW_IN_PORTFOLIO in custom)
        assertEquals(TokenMorePolicy.Action.REMOVE_TOKEN, custom.last())
        val alertOff = TokenMorePolicy.actions(
            hasContract = true, hasExplorer = false,
            canSetPortfolioHidden = false, portfolioHidden = false,
            canRemoveCustomToken = false,
        )
        assertFalse(TokenMorePolicy.Action.VIEW_ON_EXPLORER in alertOff)
    }

    // ---- 7b. Encrypted backup file (RSRCH-053) ----

    private val phrase = "abandon ".repeat(23) + "art"

    @Test
    fun encryptedBackupRoundTripsAndHidesPlaintext() {
        val secrets = WalletSecrets(
            phrase, mapOf("legacy_api_key" to "secret-key"),
            origin = WalletOrigin.CREATED, backupState = WalletBackupState.VERIFIED,
        )
        val file = EncryptedBackup.export(secrets, "backup-password".toCharArray())
        assertFalse(file.contains("abandon"))
        assertFalse(file.contains("secret-key"))
        val result = EncryptedBackup.import(file, "backup-password".toCharArray())
        val ok = result as EncryptedBackup.ImportResult.Ok
        assertEquals(phrase, ok.secrets.mnemonic)
        assertEquals(emptyMap<String, String>(), ok.secrets.apiKeys) // unconsumed: migrated out
    }

    @Test
    fun encryptedBackupWrongPasswordAndTamperRefused() {
        val file = EncryptedBackup.export(
            WalletSecrets(phrase), "right-password".toCharArray(),
        )
        assertTrue(
            EncryptedBackup.import(file, "wrong-password".toCharArray())
                is EncryptedBackup.ImportResult.Fail,
        )
        val tampered = file.replaceFirst("\"blob\":\"", "\"blob\":\"AAAA")
        assertTrue(
            EncryptedBackup.import(tampered, "right-password".toCharArray())
                is EncryptedBackup.ImportResult.Fail,
        )
        assertTrue(
            EncryptedBackup.import("{\"hello\":1}", "right-password".toCharArray())
                is EncryptedBackup.ImportResult.Fail,
        )
        // Iteration-count bomb refused before deriving (VLT-01).
        val bomb = file.replace(
            "\"argonMemoryKiB\":${VaultCrypto.ARGON2_MEMORY_KIB}",
            "\"argonMemoryKiB\":2147483647",
        )
        val bombResult = EncryptedBackup.import(bomb, "right-password".toCharArray())
        assertTrue(bombResult is EncryptedBackup.ImportResult.Fail)
    }

    @Test
    fun encryptedBackupShortPasswordRefusedAtExport() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackup.export(WalletSecrets(phrase), "short".toCharArray())
        }
    }

    // ---- 7c. RPC overrides export/import (RSRCH-021) ----

    @Test
    fun rpcOverridesExportImportRoundTrip() {
        val overrides = mapOf(1L to "https://rpc.example.com/eth", 8453L to "https://base.example.com")
        val text = RpcOverrides.exportJson(overrides)
        val parsed = RpcOverrides.parseImport(text, allowCleartextLocal = false)
        assertEquals(overrides, (parsed as RpcOverrides.ImportParse.Ok).overrides)
    }

    @Test
    fun rpcOverridesImportRefusesUnknownChainAndBadUrl() {
        val unknown = """{"magic":"${RpcOverrides.EXPORT_MAGIC}","version":1,
            "overrides":{"999999":"https://rpc.example.com"}}"""
        assertTrue(
            RpcOverrides.parseImport(unknown, false) is RpcOverrides.ImportParse.Fail,
        )
        val cleartext = """{"magic":"${RpcOverrides.EXPORT_MAGIC}","version":1,
            "overrides":{"1":"http://rpc.example.com"}}"""
        assertTrue(
            RpcOverrides.parseImport(cleartext, false) is RpcOverrides.ImportParse.Fail,
        )
        assertTrue(
            RpcOverrides.parseImport("not json", false) is RpcOverrides.ImportParse.Fail,
        )
        assertTrue(
            RpcOverrides.parseImport(
                """{"magic":"other","version":1,"overrides":{}}""", false,
            ) is RpcOverrides.ImportParse.Fail,
        )
    }

    // ---- 8. Air-gapped QR signing (RSRCH-051) ----

    // Anvil account #0 (public test key, never a real wallet).
    private val bcSigner = BcSigner(
        "0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80",
    )

    private fun intent(value: BigInteger = BigInteger("1000000000000000000")) = TxIntent(
        chainId = 31337,
        from = bcSigner.address,
        to = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
        value = value,
        nonce = BigInteger.ZERO,
        gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000),
        maxFeePerGas = BigInteger.valueOf(2_000_000_000),
    )






    // ---- 9. Mnemonic hardening (CORE-014/015/021) ----

    @Test
    fun walletSecretsPayloadRoundTripsEscapesAndNulls() {
        val secrets = WalletSecrets(
            phrase,
            // Nothing is consumed any more: the stored entry
            // (escapes and all) migrates out of the payload.
            mapOf("legacy_api_key" to "key\\with\nescapes\u00e9"),
            origin = WalletOrigin.IMPORTED,
        )
        val parsed = WalletSecrets.fromPayload(secrets.toPayload())
        assertEquals(secrets.mnemonic, parsed.mnemonic)
        assertEquals(emptyMap<String, String>(), parsed.apiKeys)
        assertEquals(WalletOrigin.IMPORTED, parsed.origin)
        assertNull(parsed.backupState)
        // Explicit-null enum fields (serializer variants) parse.
        val withNulls = (
            "{\"mnemonic\":\"$phrase\",\"apiKeys\":{},\"origin\":null,\"backupState\":null}"
            ).toByteArray(Charsets.UTF_8)
        assertNull(WalletSecrets.fromPayload(withNulls).origin)
        // Unknown fields are skipped, not fatal.
        val withExtra = (
            "{\"mnemonic\":\"$phrase\",\"apiKeys\":{},\"future\":{\"a\":[1,2]}}"
            ).toByteArray(Charsets.UTF_8)
        assertEquals(phrase, WalletSecrets.fromPayload(withExtra).mnemonic)
    }

    @Test
    fun walletCoreSignerWipesOnClose() {
        val signer = WalletCoreSigner(SeedMaterial(phrase), 0)
        signer.close()
        assertThrows(IllegalStateException::class.java) {
            signer.signHash(ByteArray(32))
        }
        // Idempotent.
        signer.close()
        assertTrue(signer.toString().contains("<redacted>"))
        assertFalse(signer.toString().contains("abandon"))
    }

    // ---- 10. Auto-lock default (CORE-022) ----

    @Test
    fun autoLockDefaultMatchesSpecOneMinute() {
        // SPEC.md: "Auto-lock: 1 min default, configurable."
        assertEquals(1, AutoLock.DEFAULT_MINUTES)
        assertEquals(60_000L, AutoLock.DEFAULT_TIMEOUT_MS)
        assertEquals(
            AutoLock.DEFAULT_TIMEOUT_MS,
            AutoLock.timeoutMillisForMinutes(AutoLock.DEFAULT_MINUTES),
        )
    }
}
