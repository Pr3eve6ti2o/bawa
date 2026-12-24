package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPSTREAM-DATA Batch 1 — pins the Licences screen's
 * entries (ui/LicencesPolicy.kt): the six attributions,
 * the Upstream MIT entry in particular, and the licence gate
 * (no Upstream endpoint string in any entry).
 */
class LicencesPolicyTest {

    @Test
    fun `ten entries listed`() {
        assertEquals(
            listOf(
                "Gem Wallet",
                "Inter",
                "JetBrains Mono",
                "Poppins",
                "Heroicons",
                "Trust Wallet Core",
                "Trust Wallet assets",
                "Web3Icons",
                "qrcode-kotlin",
                "SmolDapp tokenAssets",
            ),
            LicencesPolicy.ENTRIES.map { it.title },
        )
    }

    @Test
    fun `Upstream entry carries the MIT attribution`() {
        val upstream = LicencesPolicy.byTitle("Gem Wallet")!!
        assertEquals("MIT License", upstream.licenceName)
        assertEquals("Copyright (c) 2023 Gem Wallet", upstream.copyright)
        assertEquals("GemWallet-MIT.txt", upstream.assetFile)
        assertTrue(upstream.note.contains("57 chains"))
        assertTrue(upstream.note.contains("cc33f7cd"))
    }

    @Test
    fun `no endpoint strings in any entry`() {
        val forbidden = listOf("gemnodes", "api.gemwallet.com", "gemwallet.com")
        for (entry in LicencesPolicy.ENTRIES) {
            val haystack = listOfNotNull(
                entry.title, entry.licenceName, entry.copyright,
                entry.assetFile, entry.note,
            ).joinToString("\n")
            for (needle in forbidden) {
                assertFalse(
                    "${entry.title} contains $needle",
                    haystack.contains(needle),
                )
            }
        }
    }

    @Test
    fun `every entry points at a distinct licence text`() {
        val files = LicencesPolicy.ENTRIES.map { it.assetFile }
        assertEquals(files.size, files.toSet().size)
        for (file in files) {
            assertTrue(file.endsWith(".txt"))
            assertTrue(file.isNotBlank())
        }
        val tags = LicencesPolicy.ENTRIES.map { LicencesPolicy.testTagFor(it) }
        assertEquals(tags.size, tags.toSet().size)
    }

    @Test
    fun `WalletCore entry has no invented copyright line`() {
        // Its LICENSE file carries no copyright line —
        // the policy records that honestly (null) rather
        // than attributing a line that is not there.
        val wc = LicencesPolicy.byTitle("Trust Wallet Core")!!
        assertEquals("Apache License 2.0", wc.licenceName)
        assertEquals("WalletCore-Apache-2.0.txt", wc.assetFile)
        assertEquals(null, wc.copyright)
    }
}
