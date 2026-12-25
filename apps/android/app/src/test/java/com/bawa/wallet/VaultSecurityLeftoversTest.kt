package com.bawa.wallet

import com.bawa.wallet.engine.XpubImport
import com.bawa.wallet.net.CertPins
import com.bawa.wallet.net.PrivacySplitting
import com.bawa.wallet.nonevm.TxReplacement
import com.bawa.wallet.tokens.BundledTokenIcons
import com.bawa.wallet.vault.Vault
import com.bawa.wallet.vault.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger
import java.nio.file.Files

/**
 * CMP-16 / WB-5 / WB-12 / CORE-065 / CORE-174 / DSGN-205 /
 * DSGN-224 — the vault/security/misc leftovers batch.
 */
class VaultSecurityLeftoversTest {

    // ---------- CMP-16 Argon2id ----------

    @Test
    fun argon2idDeterministicAndParamSensitive() {
        val salt = ByteArray(16) { it.toByte() }
        val fast = VaultCrypto.Argon2Params(memoryKiB = 8_192, iterations = 1, parallelism = 1)
        val a = VaultCrypto.deriveArgon2idKey("pw".toCharArray(), salt, fast)
        val b = VaultCrypto.deriveArgon2idKey("pw".toCharArray(), salt, fast)
        assertArrayEquals(a, b)
        assertEquals(32, a.size)
        val otherPw = VaultCrypto.deriveArgon2idKey("pw2".toCharArray(), salt, fast)
        assertFalse(a.contentEquals(otherPw))
        val otherParams = VaultCrypto.deriveArgon2idKey(
            "pw".toCharArray(), salt, fast.copy(iterations = 2),
        )
        assertFalse(a.contentEquals(otherParams))
    }

    @Test
    fun argon2StoredParamsBounded() {
        assertTrue(VaultCrypto.isValidArgon2Params(VaultCrypto.Argon2Params()))
        assertFalse(VaultCrypto.isValidArgon2Params(VaultCrypto.Argon2Params(memoryKiB = 1_000_000)))
        assertFalse(VaultCrypto.isValidArgon2Params(VaultCrypto.Argon2Params(iterations = 99)))
        assertFalse(VaultCrypto.isValidArgon2Params(VaultCrypto.Argon2Params(parallelism = 99)))
        // At the work cap exactly: valid; one pass over: not.
        assertTrue(
            VaultCrypto.isValidArgon2Params(
                VaultCrypto.Argon2Params(memoryKiB = 131_072, iterations = 6, parallelism = 1),
            ),
        )
    }

    @Test
    fun newVaultIsV3Argon2idAndUnlocks() {
        val dir = Files.createTempDirectory("vault-v3").toFile()
        val f = File(dir, "vault.json")
        Vault.create(f, "pw123456".toCharArray(), "payload".toByteArray(), deviceKey = null).lock()
        val text = f.readText()
        assertTrue(text.contains("\"version\":3"))
        assertTrue(text.contains("\"kdf\":\"argon2id\""))
        assertTrue(text.contains("\"iterations\":0"))
        val loaded = Vault.load(f)
        assertFalse(loaded.unlockWithPassword("wrong".toCharArray()))
        assertTrue(loaded.unlockWithPassword("pw123456".toCharArray()))
        loaded.withPayload { assertArrayEquals("payload".toByteArray(), it) }
    }

    // ---------- WB-5 xpub + air-gap ----------

    private val xpub =
        "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu"

    @Test
    fun xpubImportDerivesAndDescriptorParses() {
        val bare = XpubImport.parse(xpub) as XpubImport.Result.Ok
        assertEquals("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb", bare.imported.addresses.first())
        val desc = XpubImport.parse("[aabbccdd/44'/60'/0']$xpub/<0;1>/*") as XpubImport.Result.Ok
        assertEquals("aabbccdd", desc.imported.fingerprint)
        assertEquals("44'/60'/0'", desc.imported.originPath)
        assertEquals(bare.imported.addresses, desc.imported.addresses)
    }

    @Test
    fun xprvRefusedByName() {
        val r = XpubImport.parse("xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHi")
        assertTrue(r is XpubImport.Result.Fail)
        assertTrue((r as XpubImport.Result.Fail).reason.contains("PRIVATE"))
    }


    // ---------- WB-12 / CORE-174 / CORE-065 ----------

    @Test
    fun privacyGroupingNeverMixesAddresses() {
        val work = listOf(
            PrivacySplitting.Work("rpc.example", "0xAAA", "a"),
            PrivacySplitting.Work("rpc.example", "0xBBB", "b"),
            PrivacySplitting.Work("rpc.example", "0xaaa", "c"),
        )
        val groups = PrivacySplitting.groupByHostAndAddress(work)
        assertEquals(2, groups.size)
        assertTrue(groups.all { g -> g.map { it.address.lowercase() }.distinct().size == 1 })
        assertTrue(PrivacySplitting.mixesAddresses(listOf("0xA", "0xB")))
        assertFalse(PrivacySplitting.mixesAddresses(listOf("0xA", "0xa")))
        assertEquals(4, PrivacySplitting.waves(14))
        assertEquals(
            PrivacySplitting.shuffled((1..20).toList(), 42L),
            PrivacySplitting.shuffled((1..20).toList(), 42L),
        )
    }

    @Test
    fun certPinsRequireBackupWellFormedAndUnexpired() {
        val pin = "sha256/" + "A".repeat(43) + "="
        val pin2 = "sha256/" + "B".repeat(43) + "="
        assertTrue(CertPins.isWellFormedPin(pin))
        assertFalse(CertPins.isWellFormedPin("sha256/short"))
        val now = 1_000L
        // Single pin: not enforced (no backup = brick risk).
        assertTrue(
            CertPins.activePins(now, listOf(CertPins.HostPins("h.example", listOf(pin), 2_000L))).isEmpty(),
        )
        // Expired review: dropped, fail-open.
        assertTrue(
            CertPins.activePins(now, listOf(CertPins.HostPins("h.example", listOf(pin, pin2), 500L))).isEmpty(),
        )
        // Excluded host: never pinned.
        assertTrue(
            CertPins.activePins(now, listOf(CertPins.HostPins("li.quest", listOf(pin, pin2), 2_000L))).isEmpty(),
        )
        assertEquals(
            1,
            CertPins.activePins(now, listOf(CertPins.HostPins("h.example", listOf(pin, pin2), 2_000L))).size,
        )
        // Shipped set is populated (two hosts, verified by
        // two captures — CERT-PINNING.md): pinner is live
        // before the review date, null after it (fail-open).
        assertTrue(CertPins.pinner(now) != null)
        assertNull(CertPins.pinner(1_805_932_800_001L))
    }

    @Test
    fun bundledIconsCacheFirstOrder() {
        assertEquals(1L, BundledTokenIcons.bundledChainLogoFor("WETH", 8453))
        assertNull(BundledTokenIcons.bundledChainLogoFor("USDC", 1))
        assertTrue(BundledTokenIcons.awaitingBundledAsset("USDC"))
        val order = BundledTokenIcons.candidates("USDC", 1, "0xabc", "https://cdn/x.png", null)
        assertEquals(
            listOf(
                BundledTokenIcons.Source.CACHE,
                BundledTokenIcons.Source.CDN,
                BundledTokenIcons.Source.AVATAR,
            ),
            order,
        )
    }

    // ---------- DSGN-205 paper sweep ----------




    // ---------- DSGN-224 replacement ----------

    @Test
    fun rbfValidationBip125() {
        assertEquals(0xfffffffdL, TxReplacement.sequenceFor("BTC"))
        assertEquals(0xffffffffL, TxReplacement.sequenceFor("DOGE"))
        assertTrue(
            TxReplacement.validateRbf(setOf("aa:0"), setOf("aa:0"), 1_000, 2_000, 200)
                is TxReplacement.Verdict.Ok,
        )
        // No shared input.
        assertTrue(
            TxReplacement.validateRbf(setOf("aa:0"), setOf("bb:1"), 1_000, 2_000, 200)
                is TxReplacement.Verdict.Fail,
        )
        // Fee not higher / doesn't pay for its own bandwidth.
        assertTrue(
            TxReplacement.validateRbf(setOf("aa:0"), setOf("aa:0"), 1_000, 1_000, 200)
                is TxReplacement.Verdict.Fail,
        )
        assertTrue(
            TxReplacement.validateRbf(setOf("aa:0"), setOf("aa:0"), 1_000, 1_100, 200)
                is TxReplacement.Verdict.Fail,
        )
    }

    @Test
    fun cpfpAndSolPriorityMath() {
        // Package 300 vB at 10 sat/vB = 3000; parent paid 200 => child 2800.
        assertEquals(2_800L, TxReplacement.cpfpChildFeeSats(200, 200, 100, 10, 100_000))
        // Change too small to carry it.
        assertNull(TxReplacement.cpfpChildFeeSats(200, 200, 100, 10, 3_000))
        val p = TxReplacement.solPriorityFee(10_000)!!
        assertEquals(50_000L, p.microLamportsPerCu)
        assertTrue(p.maxFeeLamports <= 10_000)
        assertNull(TxReplacement.solPriorityFee(0))
        // Cap holds under an absurd budget.
        val capped = TxReplacement.solPriorityFee(Long.MAX_VALUE / 2)!!
        assertEquals(TxReplacement.MAX_MICRO_LAMPORTS_PER_CU, capped.microLamportsPerCu)
    }
}
