package com.bawa.wallet.ui

import android.content.SharedPreferences
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.RpcLogHistory
import com.bawa.wallet.history.TxDetailPolicy
import com.bawa.wallet.market.ChartScrubPolicy
import com.bawa.wallet.positions.AaveAssetRow
import com.bawa.wallet.positions.PositionsCodec
import com.bawa.wallet.positions.PositionsPolicy
import com.bawa.wallet.send.EthSimulate
import com.bawa.wallet.send.PhishingDomains
import com.bawa.wallet.ui.screens.positionExits
import com.bawa.wallet.positions.LidoPosition
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.vault.Vault
import com.bawa.wallet.vault.VaultCrypto
import com.bawa.wallet.vault.WalletBackupState
import com.bawa.wallet.vault.WalletSecrets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * BUGFIX B4b regression tests: OP-DEVICE-CIPHER, DSGN-295,
 * WB-3, WB-15, WB-30, CORE-017/172 (source pin), CORE-034/124,
 * CORE-380/RSRCH-270, CORE-405, DL-013, RSRCH-052, RSRCH-289
 * (source pin), RSRCH-308, WB-16/CORE-293.
 */
class BugfixB4bTest {

    private val phrase =
        "abandon abandon abandon abandon abandon abandon " +
            "abandon abandon abandon abandon abandon about"
    private val owner = "0x1111111111111111111111111111111111111111"

    private class FakePrefs : SharedPreferences {
        val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(k: String, d: String?): String? =
            map[k] as? String ?: d
        override fun getStringSet(k: String, d: MutableSet<String>?):
            MutableSet<String>? = d
        override fun getInt(k: String, d: Int): Int = map[k] as? Int ?: d
        override fun getLong(k: String, d: Long): Long = map[k] as? Long ?: d
        override fun getFloat(k: String, d: Float): Float = d
        override fun getBoolean(k: String, d: Boolean): Boolean =
            map[k] as? Boolean ?: d
        override fun contains(k: String): Boolean = k in map
        override fun edit(): SharedPreferences.Editor = Editor()
        override fun registerOnSharedPreferenceChangeListener(
            l: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            l: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        inner class Editor : SharedPreferences.Editor {
            override fun putString(k: String, v: String?) = apply { map[k] = v }
            override fun putStringSet(k: String, v: MutableSet<String>?) = this
            override fun putInt(k: String, v: Int) = apply { map[k] = v }
            override fun putLong(k: String, v: Long) = apply { map[k] = v }
            override fun putFloat(k: String, v: Float) = this
            override fun putBoolean(k: String, v: Boolean) =
                apply { map[k] = v }
            override fun remove(k: String) = apply { map.remove(k) }
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean = true
            override fun apply() = Unit
        }
    }

    // ---- OP-DEVICE-CIPHER ----

    @Test
    fun legacyDeviceBlobSetsResealFlagAndResealMigrates() {
        val dir = createTempDir("b4b-vault")
        val file = File(dir, "vault.json")
        val dk = VaultCrypto.newDataKey()
        val deviceKey = VaultCrypto.randomBytes(32)
        val salt = VaultCrypto.newSalt()
        val pwKey = VaultCrypto.derivePasswordKey("pw123456".toCharArray(), salt)
        val b64 = Base64.getEncoder()
        val payload = WalletSecrets(phrase).toPayload()
        // Hand-built v1 record: every slot sealed under v1 AAD.
        val json = """{"version":1,"saltB64":"${b64.encodeToString(salt)}",""" +
            """"iterations":${VaultCrypto.PBKDF2_ITERATIONS},""" +
            """"passwordWrappedDkB64":"${b64.encodeToString(
                VaultCrypto.seal(pwKey, dk, "bawa-vault/pw-wrap/v1".toByteArray()),
            )}", """ +
            """"deviceWrappedDkB64":"${b64.encodeToString(
                VaultCrypto.seal(deviceKey, dk, "bawa-vault/dev-wrap/v1".toByteArray()),
            )}", """ +
            """"payloadCipherB64":"${b64.encodeToString(
                VaultCrypto.seal(dk, payload, "bawa-vault/payload/v1".toByteArray()),
            )}"}"""
        file.writeText(json)

        val vault = Vault.load(file)
        val iv = vault.deviceWrapIv()!!
        val unwrap = Cipher.getInstance("AES/GCM/NoPadding")
        unwrap.init(
            Cipher.DECRYPT_MODE, SecretKeySpec(deviceKey, "AES"),
            GCMParameterSpec(128, iv),
        )
        assertTrue(vault.unlockWithDeviceCipher(unwrap))
        assertTrue(
            "legacy device blob must flag for re-seal",
            vault.deviceWrapNeedsReseal,
        )
        // Re-seal with an authenticated encrypt cipher.
        val wrap = Cipher.getInstance("AES/GCM/NoPadding")
        wrap.init(Cipher.ENCRYPT_MODE, SecretKeySpec(deviceKey, "AES"))
        assertTrue(vault.resealDeviceWrap(wrap))
        assertFalse(vault.deviceWrapNeedsReseal)
        vault.lock()
        // The re-sealed blob opens under v2 and no longer flags.
        val reloaded = Vault.load(file)
        val unwrap2 = Cipher.getInstance("AES/GCM/NoPadding")
        unwrap2.init(
            Cipher.DECRYPT_MODE, SecretKeySpec(deviceKey, "AES"),
            GCMParameterSpec(128, reloaded.deviceWrapIv()!!),
        )
        assertTrue(reloaded.unlockWithDeviceCipher(unwrap2))
        assertFalse(reloaded.deviceWrapNeedsReseal)
        assertEquals(
            phrase,
            reloaded.withPayload { WalletSecrets.fromPayload(it).mnemonic },
        )
        // Locked reseal refuses.
        reloaded.lock()
        val wrap2 = Cipher.getInstance("AES/GCM/NoPadding")
        wrap2.init(Cipher.ENCRYPT_MODE, SecretKeySpec(deviceKey, "AES"))
        assertFalse(reloaded.resealDeviceWrap(wrap2))
    }

    // ---- DSGN-295 + RSRCH-052 ----

    @Test
    fun backupVerifiedTimestampRoundTripsAndCorruptFailsClosed() {
        val secrets = WalletSecrets(
            phrase,
            backupState = WalletBackupState.VERIFIED,
            backupVerifiedAtMs = 1_700_000_000_000L,
        )
        val parsed = WalletSecrets.fromPayload(secrets.toPayload())
        assertEquals(1_700_000_000_000L, parsed.backupVerifiedAtMs)
        // Zero is omitted: byte-identical to pre-B4b payloads.
        val plain = WalletSecrets(phrase).toPayload()
        assertFalse(String(plain).contains("backupVerifiedAtMs"))
        assertEquals(0L, WalletSecrets.fromPayload(plain).backupVerifiedAtMs)
        // Corrupt-typed timestamp fails closed.
        val corrupt = String(secrets.toPayload())
            .replace("1700000000000", "\"soon\"")
        val threw = runCatching {
            WalletSecrets.fromPayload(corrupt.toByteArray())
        }.isFailure
        assertTrue(threw)
    }

    @Test
    fun latchNeedsMinimumSeenTimeAndDrillDueRules() {
        assertFalse(OnboardingLatchPolicy.canContinue(null, 10_000))
        assertFalse(OnboardingLatchPolicy.canContinue(9_000, 10_000))
        assertTrue(OnboardingLatchPolicy.canContinue(8_000, 10_000))
        assertTrue(
            OnboardingLatchPolicy.repromptRequired(WalletBackupState.DEFERRED),
        )
        assertFalse(
            OnboardingLatchPolicy.repromptRequired(WalletBackupState.VERIFIED),
        )
        val now = 100L * 24 * 60 * 60 * 1000
        val verifiedAt = now - BackupReminderPolicy.DRILL_INTERVAL_MS
        assertTrue(
            BackupReminderPolicy.drillDue(
                true, WalletBackupState.VERIFIED, verifiedAt, now,
            ),
        )
        assertFalse(
            BackupReminderPolicy.drillDue(
                false, WalletBackupState.VERIFIED, verifiedAt, now,
            ),
        )
        assertFalse(
            BackupReminderPolicy.drillDue(
                true, WalletBackupState.DEFERRED, verifiedAt, now,
            ),
        )
        assertFalse(
            BackupReminderPolicy.drillDue(
                true, WalletBackupState.VERIFIED, 0L, now,
            ),
        )
        assertFalse(
            BackupReminderPolicy.drillDue(
                true, WalletBackupState.VERIFIED, now - 1000, now,
            ),
        )
    }

    // ---- WB-3 ----

    @Test
    fun phishingListedLookalikeAndNotListed() {
        assertTrue(
            PhishingDomains.check("https://metamask-wallet-verify.com/x")
                is PhishingDomains.Verdict.Listed,
        )
        assertTrue(
            PhishingDomains.check("https://login.metamask-wallet-verify.com")
                is PhishingDomains.Verdict.Listed,
        )
        assertTrue(
            PhishingDomains.check("https://uniswap-airdrop-claim.example.com")
                is PhishingDomains.Verdict.Lookalike,
        )
        assertTrue(
            PhishingDomains.check("https://metamask.example.com")
                is PhishingDomains.Verdict.Lookalike,
        )
        // Canonical hosts and their subdomains are not flagged.
        assertFalse(
            PhishingDomains.isFlagged(
                PhishingDomains.check("https://app.uniswap.org/swap"),
            ),
        )
        assertFalse(
            PhishingDomains.isFlagged(
                PhishingDomains.check("https://metamask.io"),
            ),
        )
        // Unknown host: not listed, labelled not-safe.
        val unknown = PhishingDomains.check("https://example.com")
        assertTrue(unknown is PhishingDomains.Verdict.NotListed)
        assertNull(PhishingDomains.warningLine(unknown))
        assertTrue(PhishingDomains.NOT_LISTED_LINE.contains("not a safety"))
        // Every Discover catalogue host passes its own check.
        com.bawa.wallet.discover.DiscoverCatalog.ENTRIES.forEach { entry ->
            assertFalse(
                "catalogue host flagged: ${entry.host}",
                PhishingDomains.isFlagged(
                    PhishingDomains.check(entry.launchUrl),
                ),
            )
        }
    }

    // ---- WB-15 + RSRCH-308 ----

    private fun selectorOf(signature: String): String {
        val digest = Keccak.Digest256().digest(signature.toByteArray())
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    @Test
    fun exitSelectorsAndCalldata() {
        assertEquals(
            selectorOf(PositionsCodec.SIG_AAVE_WITHDRAW),
            PositionsCodec.SELECTOR_AAVE_WITHDRAW,
        )
        assertEquals(
            selectorOf(PositionsCodec.SIG_WSTETH_UNWRAP),
            PositionsCodec.SELECTOR_WSTETH_UNWRAP,
        )
        assertEquals(
            selectorOf(PositionsCodec.SIG_NPM_DECREASE),
            PositionsCodec.SELECTOR_NPM_DECREASE,
        )
        assertEquals(
            selectorOf(PositionsCodec.SIG_NPM_COLLECT),
            PositionsCodec.SELECTOR_NPM_COLLECT,
        )
        assertEquals(
            selectorOf(PositionsCodec.SIG_NPM_MULTICALL),
            PositionsCodec.SELECTOR_NPM_MULTICALL,
        )
        val withdraw = PositionsCodec.aaveWithdrawAllCalldata(
            "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", owner,
        )
        assertTrue(withdraw.startsWith("0x69328dec"))
        assertTrue(withdraw.contains("f".repeat(64))) // uint max
        assertTrue(withdraw.endsWith(owner.removePrefix("0x")))
        val exit = PositionsCodec.uniExitCalldata(
            BigInteger.valueOf(42), BigInteger.valueOf(1000), owner, 123L,
        )
        assertTrue(exit.startsWith("0xac9650d8"))
        assertTrue(exit.contains(PositionsCodec.SELECTOR_NPM_DECREASE))
        assertTrue(exit.contains(PositionsCodec.SELECTOR_NPM_COLLECT))
        // Exits built only from proven legs.
        val snapshot = PositionsSnapshot(
            blockNumber = 1, readAtMillis = 0,
            aave = ProtocolOutcome.Empty,
            lido = ProtocolOutcome.Ok(
                LidoPosition(
                    stEthRaw = BigInteger.ZERO,
                    wstEthRaw = BigInteger.valueOf(5),
                    stEthPerWstEthRaw = null,
                    stEthUsd = null, wstEthUsd = null,
                ),
            ),
            uniswap = ProtocolOutcome.Empty,
            trackedWrappers = emptyList(),
        )
        val exits = positionExits(snapshot, owner, 123L)
        assertEquals(1, exits.size)
        assertTrue(exits[0].labelKey.contains("wstETH"))
        assertFalse(PositionsPolicy.exitOffered(true, false, true))
        assertFalse(PositionsPolicy.exitOffered(false, true, true))
        assertTrue(PositionsPolicy.exitOffered(false, false, true))
    }

    @Test
    fun blendedApyWeightedAndWithheld() {
        fun row(
            suppliedUsd: String?, borrowedUsd: String?,
            supplyRay: String, borrowRay: String,
        ) = AaveAssetRow(
            contract = "0x0000000000000000000000000000000000000001",
            symbol = "USDC", name = "USD Coin", decimals = 6,
            suppliedRaw = if (suppliedUsd == null) {
                BigInteger.ZERO
            } else {
                BigInteger.TEN
            },
            borrowedRaw = if (borrowedUsd == null) {
                BigInteger.ZERO
            } else {
                BigInteger.TEN
            },
            suppliedUsd = suppliedUsd?.let { BigDecimal(it) },
            borrowedUsd = borrowedUsd?.let { BigDecimal(it) },
            supplyRateRay = BigInteger(supplyRay),
            borrowRateRay = BigInteger(borrowRay),
            collateral = true,
        )
        // 5% supply APR on $1000, no debt -> about +5.13% APY.
        val blended = PositionsPolicy.blendedApy(
            listOf(row("1000", null, "50000000000000000000000000", "0")),
            otherPositionsHeld = false,
        )!!
        assertEquals("+5.13%", blended.percentText)
        assertFalse(blended.partial)
        // Borrow leg drags the blend; partial label with others.
        val withDebt = PositionsPolicy.blendedApy(
            listOf(
                row(
                    "1000", "500",
                    "50000000000000000000000000",
                    "100000000000000000000000000",
                ),
            ),
            otherPositionsHeld = true,
        )!!
        assertTrue(withDebt.partial)
        // Unpriced held leg withholds.
        val unpriced = AaveAssetRow(
            contract = "0x0000000000000000000000000000000000000002",
            symbol = "DAI", name = "Dai", decimals = 18,
            suppliedRaw = BigInteger.TEN, borrowedRaw = BigInteger.ZERO,
            suppliedUsd = null, borrowedUsd = null,
            supplyRateRay = BigInteger.ZERO,
            borrowRateRay = BigInteger.ZERO, collateral = true,
        )
        assertNull(PositionsPolicy.blendedApy(listOf(unpriced), false))
        assertNull(PositionsPolicy.blendedApy(emptyList(), false))
    }

    // ---- WB-30 ----

    @Test
    fun dailyCapOverrideAndLedger() {
        val settings = StepUpSettings(
            dailyCapEnabled = true, dailyCapUsd = BigDecimal("500"),
        )
        assertFalse(
            StepUpPolicy.dailyCapOverrideRequired(
                settings, StepUpValue.Priced(BigDecimal("400")),
                BigDecimal("50"),
            ),
        )
        assertTrue(
            StepUpPolicy.dailyCapOverrideRequired(
                settings, StepUpValue.Priced(BigDecimal("400")),
                BigDecimal("200"),
            ),
        )
        assertTrue(
            StepUpPolicy.dailyCapOverrideRequired(
                settings, StepUpValue.Unpriceable, BigDecimal.ZERO,
            ),
        )
        assertFalse(
            StepUpPolicy.dailyCapOverrideRequired(
                settings, StepUpValue.NotApplicable, BigDecimal("9999"),
            ),
        )
        assertFalse(
            StepUpPolicy.dailyCapOverrideRequired(
                StepUpSettings(), StepUpValue.Priced(BigDecimal("9999")),
                BigDecimal.ZERO,
            ),
        )
        val prefs = FakePrefs()
        StepUpPolicy.recordSpend(prefs, "2026-12-11", BigDecimal("120"))
        StepUpPolicy.recordSpend(prefs, "2026-12-11", BigDecimal("30"))
        assertEquals(
            BigDecimal("150"),
            StepUpPolicy.spentToday(prefs, "2026-12-11"),
        )
        assertEquals(
            BigDecimal.ZERO,
            StepUpPolicy.spentToday(prefs, "2026-12-12"),
        )
        // Settings round-trip keeps the cap.
        StepUpPolicy.save(prefs, settings)
        val loaded = StepUpPolicy.load(prefs)
        assertTrue(loaded.dailyCapEnabled)
        assertEquals(BigDecimal("500"), loaded.dailyCapUsd)
    }

    // ---- CORE-034/124 ----

    @Test
    fun ethSimulateParseAndUnsupportedClass() {
        val ok = Json.parseToJsonElement(
            """[{"calls":[{"status":"0x1","returnData":"0x"}]}]""",
        )
        assertEquals(EthSimulate.Outcome.Ok, EthSimulate.parse(ok))
        val reverted = Json.parseToJsonElement(
            """[{"calls":[{"status":"0x0","error":{"message":"execution reverted"}}]}]""",
        )
        val outcome = EthSimulate.parse(reverted)
        assertTrue(outcome is EthSimulate.Outcome.Reverted)
        assertEquals(
            "execution reverted",
            (outcome as EthSimulate.Outcome.Reverted).reason,
        )
        assertEquals(
            EthSimulate.Outcome.Unsupported,
            EthSimulate.parse(Json.parseToJsonElement("""{"nope":1}""")),
        )
        assertTrue(
            EthSimulate.isUnsupportedError(
                "RPC error: {\"code\":-32601,\"message\":\"method not found\"}",
            ),
        )
        assertFalse(EthSimulate.isUnsupportedError("execution reverted"))
        val params = EthSimulate.params(
            owner, owner, BigInteger.TEN, "0xa9059cbb",
        ).toString()
        assertTrue(params.contains("blockStateCalls"))
        assertTrue(params.contains("\"validation\":true"))
    }

    // ---- CORE-380/RSRCH-270 ----

    @Test
    fun chartScrubA11yPolicy() {
        assertEquals(23, ChartScrubPolicy.steppedIndex(null, -1, 24))
        assertEquals(0, ChartScrubPolicy.steppedIndex(null, 1, 24))
        assertEquals(23, ChartScrubPolicy.steppedIndex(23, 1, 24))
        assertEquals(0, ChartScrubPolicy.steppedIndex(0, -1, 24))
        assertNull(ChartScrubPolicy.steppedIndex(null, 1, 0))
        assertEquals("Point 3 of 24", ChartScrubPolicy.positionLabel(2, 24))
        val desc = ChartScrubPolicy.chartDescription(24, 2, "Tue · $1.00")
        assertTrue(desc.contains("Previous point"))
        assertTrue(desc.contains("Point 3 of 24"))
        assertTrue(desc.contains("$1.00"))
    }

    // ---- CORE-405 ----

    @Test
    fun txDetailParse() {
        val tx = Json.parseToJsonElement(
            """{"blockNumber":"0x10","nonce":"0x5","from":"$owner",""" +
                """"to":"$owner","value":"0xde0b6b3a7640000",""" +
                """"input":"0xa9059cbb0000","gasPrice":"0x2540be400"}""",
        ).jsonObject
        val receipt = Json.parseToJsonElement(
            """{"blockNumber":"0x10","gasUsed":"0x5208",""" +
                """"effectiveGasPrice":"0x2540be400","status":"0x1"}""",
        ).jsonObject
        val detail = TxDetailPolicy.parse(tx, receipt)
        assertEquals(16L, detail.blockNumber)
        assertEquals(5L, detail.nonce)
        assertEquals(BigInteger.valueOf(21000), detail.gasUsed)
        assertEquals(true, detail.statusOk)
        assertEquals("a9059cbb", detail.inputSelector)
        assertEquals(
            BigInteger.valueOf(21000) * BigInteger("10000000000"),
            detail.feeWei,
        )
        assertEquals("10 gwei", TxDetailPolicy.gweiText(detail.effectiveGasPriceWei))
        val empty = TxDetailPolicy.parse(null, null)
        assertNull(empty.blockNumber)
        assertNull(empty.feeWei)
    }


    @Test
    fun rpcLogParseAndBoundsLabel() {
        val topic = { addr: String ->
            "0x" + "0".repeat(24) + addr.removePrefix("0x")
        }
        val other = "0x2222222222222222222222222222222222222222"
        val logs = Json.parseToJsonElement(
            """[
              {"address":"0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
               "topics":["${RpcLogHistory.TRANSFER_TOPIC}",
                         "${topic(other)}","${topic(owner)}"],
               "data":"0x0000000000000000000000000000000000000000000000000000000005f5e100",
               "blockNumber":"0x100","transactionHash":"0xaaa","removed":false},
              {"address":"0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
               "topics":["${RpcLogHistory.TRANSFER_TOPIC}",
                         "${topic(owner)}","${topic(other)}"],
               "data":"0x01","blockNumber":"0x101",
               "transactionHash":"0xbbb","removed":false},
              {"address":"0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
               "topics":["${RpcLogHistory.TRANSFER_TOPIC}",
                         "${topic(other)}","${topic(other)}"],
               "data":"0x01","blockNumber":"0x102",
               "transactionHash":"0xccc","removed":false}
            ]""",
        ) as kotlinx.serialization.json.JsonArray
        val items = RpcLogHistory.parseLogs(Chain.ETHEREUM, owner, logs)
        assertEquals(2, items.size)
        assertEquals(0x101L, items[0].blockNumber)
        assertEquals("100000000", items[1].valueRaw)
        assertNull(items[0].timestampMillis)
        val label = RpcLogHistory.boundsLabel(50_000)
        assertTrue(label.contains("50,000 blocks"))
        assertTrue(label.contains("Native transfers"))
        assertTrue(label.contains("aren't shown"))
        // FINAL: unreadable window never reads "last 0 blocks".
        val unread = RpcLogHistory.boundsLabel(0)
        assertTrue(unread.contains("couldn't be read"))
        assertTrue(!unread.contains("0 blocks"))
    }

    // ---- CORE-017/172 + RSRCH-289 source pins ----

    @Test
    fun strongBoxAndStickyHeaderSourcePins() {
        val provider = File(
            "src/main/java/com/bawa/wallet/vault/AndroidKeystoreProvider.kt",
        ).takeIf { it.exists() }?.readText()
            ?: File(
                "app/src/main/java/com/bawa/wallet/vault/" +
                    "AndroidKeystoreProvider.kt",
            ).readText()
        assertTrue(provider.contains("setIsStrongBoxBacked(true)"))
        assertTrue(provider.contains("StrongBoxUnavailableException"))
        assertTrue(provider.contains("wrapCipherForReseal"))
        val portfolio = File(
            "src/main/java/com/bawa/wallet/ui/screens/Portfolio.kt",
        ).takeIf { it.exists() }?.readText()
            ?: File(
                "app/src/main/java/com/bawa/wallet/ui/screens/Portfolio.kt",
            ).readText()
        // RECHECK2 RC-2: the small/zero-balances sticky
        // header was removed with the collapse itself
        // (Bawa: display all coins normally); pin its
        // absence so the collapse cannot creep back.
        assertTrue(!portfolio.contains("home-small-balances"))
        assertTrue(portfolio.contains("CustomAccessibilityAction"))
    }
}
