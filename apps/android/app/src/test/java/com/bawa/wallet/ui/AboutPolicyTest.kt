package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADJ / QA-017: the About block's facts, pinned — the
 * version is read from the installed package and formatted
 * here; an unreadable value renders as Unknown, never as
 * a hardcoded constant the next bump would falsify.
 */
class AboutPolicyTest {

    private fun facts(
        versionName: String? = "0.1.0",
        versionCode: Long? = 1L,
        packageName: String = "com.bawa.wallet",
        debuggable: Boolean = true,
    ) = AboutPolicy.Facts(versionName, versionCode, packageName, debuggable)

    @Test
    fun fullFactsRenderEveryRowInOrder() {
        assertEquals(
            listOf(
                AboutPolicy.Row("App", "Bawa wallet"),
                AboutPolicy.Row("Version", "0.1.0 (1)"),
                AboutPolicy.Row("Package", "com.bawa.wallet"),
                AboutPolicy.Row("Build", "Debug"),
                AboutPolicy.Row("Wallet engine", AboutPolicy.ENGINE_LINE),
            ),
            AboutPolicy.rows(facts()),
        )
    }

    @Test
    fun versionTextCombinesNameAndCode() {
        assertEquals("0.1.0 (1)", AboutPolicy.versionText(facts()))
        assertEquals(
            "2.3.4 (42)",
            AboutPolicy.versionText(facts(versionName = "2.3.4", versionCode = 42L)),
        )
    }

    @Test
    fun versionTextFallsBackToTheNameAloneWhenTheCodeIsUnreadable() {
        assertEquals(
            "0.1.0",
            AboutPolicy.versionText(facts(versionCode = null)),
        )
    }

    @Test
    fun versionTextIsUnknownWhenTheNameIsUnreadable() {
        assertEquals(
            AboutPolicy.UNKNOWN,
            AboutPolicy.versionText(facts(versionName = null)),
        )
        assertEquals(
            AboutPolicy.UNKNOWN,
            AboutPolicy.versionText(facts(versionName = "  ")),
        )
    }

    @Test
    fun buildRowFollowsTheDebuggableFlag() {
        assertEquals(
            "Debug",
            AboutPolicy.rows(facts(debuggable = true)).single { it.label == "Build" }.value,
        )
        assertEquals(
            "Release",
            AboutPolicy.rows(facts(debuggable = false)).single { it.label == "Build" }.value,
        )
    }

    // Reference-shape About (16 Dec 2026, CORRECTION-PLAN
    // §3): exactly the wallet's own facts, in order.
    @Test
    fun screenEntriesAreTheWalletFactsInOrder() {
        assertEquals(
            listOf(
                AboutPolicy.Entry(
                    "app", "Bawa wallet", "Version 0.1.0 (1)",
                ),
                AboutPolicy.Entry(
                    "custody",
                    "Self-custody multichain wallet",
                    "Keys stay on this device. No account, no backend.",
                ),
                AboutPolicy.Entry(
                    "security",
                    "Security & privacy",
                    "Lock, privacy and safety controls",
                    navigates = true,
                ),
                AboutPolicy.Entry(
                    "licences",
                    "License",
                    "11 open-source licences",
                    navigates = true,
                ),
            ),
            AboutPolicy.screenEntries(facts(), licenceCount = 11),
        )
    }

    @Test
    fun screenEntriesCarryNoCommunityOrInventedLinks() {
        val entries = AboutPolicy.screenEntries(facts(), licenceCount = 11)
        val text = entries.joinToString(" ") { "${it.title} ${it.subtitle}" }
        listOf(
            "Discord", "Telegram", "Translators", "Source code",
            "Networks", "http", "www.", "@",
        ).forEach { forbidden ->
            assertFalse(
                "About must not carry $forbidden",
                text.contains(forbidden, ignoreCase = true),
            )
        }
        // Only the two existing surfaces navigate; the fact
        // rows (app, package, custody) never do.
        assertEquals(
            listOf("security", "licences"),
            entries.filter { it.navigates }.map { it.id },
        )
        // BH-219: no package-name row on About.
        assertEquals(
            listOf("app", "custody", "security", "licences"),
            entries.map { it.id },
        )
    }

    @Test
    fun screenEntriesAreHonestWhenFactsAreUnreadable() {
        val entries = AboutPolicy.screenEntries(
            facts(versionName = null, versionCode = null, packageName = ""),
            licenceCount = 0,
        )
        assertEquals(
            "Version ${AboutPolicy.UNKNOWN}",
            entries.single { it.id == "app" }.subtitle,
        )
        assertEquals(
            AboutPolicy.UNKNOWN,
            entries.single { it.id == "licences" }.subtitle,
        )
        assertTrue(
            AboutPolicy.screenEntries(facts(), licenceCount = 1)
                .single { it.id == "licences" }
                .subtitle == "1 open-source licence",
        )
    }

    @Test
    fun blankPackageRendersUnknown() {
        assertEquals(
            AboutPolicy.UNKNOWN,
            AboutPolicy.rows(facts(packageName = "")).single { it.label == "Package" }.value,
        )
    }
}
