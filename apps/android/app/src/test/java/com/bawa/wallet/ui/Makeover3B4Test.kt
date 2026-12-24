package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B4 connect/people pins: one-kit migration in
 * the six section files, consequence copy present verbatim,
 * one search-field grammar in the touched sections.
 */
class Makeover3B4Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val sectionFiles = listOf(
        "ui/screens/Discover.kt",
        "ui/screens/Accounts.kt", "ui/screens/Contacts.kt",
        "ui/screens/GlobalSearch.kt", "ui/screens/AddToken.kt",
        "ui/screens/Scan.kt",
    )

    @Test fun sectionsHaveNoRawButtonsWrappersDpOrAlphaLiterals() {
        val raw = Regex("""(?<![A-Za-z])(Button|TextButton|OutlinedButton|IconButton|FilterChip)\(""")
        val wrapper = Regex(
            """(?<![A-Za-z])(InfoRow|SectionLabel|WarningBanner|DetailsExpander|""" +
                """HubRow|SheetFact|PickerField|QuickAction|StatusChip|GroupCard|FilterButton)\(""",
        )
        sectionFiles.forEach { f ->
            val src = read(f)
            assertEquals("$f raw buttons", 0, raw.findAll(src).count())
            assertEquals("$f wrapper call sites", 0, wrapper.findAll(src).count())
            assertEquals("$f dp literals", 0, Regex("""\d+\.dp""").findAll(src).count())
            assertEquals(
                "$f alpha literals", 0,
                Regex("""alpha = 0\.""").findAll(src).count(),
            )
            if (f.contains("Accounts")) assertTrue("$f Manage header", src.contains("\"Manage wallet\"")) else assertTrue("$f HouseTopBar", src.contains("HouseTopBar("))
        }
        // One search-field grammar in the touched sections;
        // the expanding-hint species is retired there.
        assertTrue(read("ui/screens/Discover.kt").contains("HouseSearchField("))
        assertTrue(read("ui/screens/GlobalSearch.kt").contains("HouseSearchField("))
        assertFalse(read("ui/screens/Discover.kt").contains("ExpandingSearchField("))
        assertFalse(read("ui/screens/GlobalSearch.kt").contains("ExpandingSearchField("))
        assertTrue(read("ui/screens/Discover.kt").contains("HouseSelectChip("))
        // Contacts' two homes share the row grammar: the
        // Settings section uses the screens HouseRow, not the
        // duplicate ui.HouseRow species.
        assertFalse(read("ui/screens/Contacts.kt").contains("com.bawa.wallet.ui.HouseRow("))
    }

    @Test fun addTokenScanSearchSafetyStaysVerbatim() {
        val add = read("ui/screens/AddToken.kt")
        // Fake-token warning + permanent-screen ack gate.
        // SA-01 batch10: copy in EN/ES resources (verbatim
        // pinned in I18nSliceTest), keys wired here.
        assertTrue(add.contains("R.string.addtoken_names_faked_mint")) // VA-40
        assertTrue(add.contains("R.string.addtoken_names_faked_contract"))
        assertTrue(add.contains("\"addtoken-screen-ack\""))
        assertTrue(add.contains("FailureKind.PERMANENT"))
        val scan = read("ui/screens/Scan.kt")
        // Routing + phishing refusal + manual fallback intact.
        assertTrue(scan.contains("ScanRouting.classify"))
        assertTrue(scan.contains("PhishingDomains"))
        assertTrue(scan.contains("\"scan-manual\""))
        // SA-01 batch12: copy in EN/ES resources (EN
        // verbatim pinned in I18nSliceTest), key wired here.
        assertTrue(scan.contains("R.string.scan_centre_one_qr"))
        val search = read("ui/screens/GlobalSearch.kt")
        // Paste candidate never adds; it routes to review.
        assertTrue(search.contains("\"global-search-paste-candidate\""))
        assertTrue(search.contains("globalsearch_not_a_recommendation"))
        val contacts = read("ui/screens/Contacts.kt")
        // Editor validation order/messages intact.
        assertTrue(contacts.contains("R.string.contacts_enter_address"))
        assertTrue(
            contacts.contains("R.string.contacts_every_address_valid"),
        )
    }
}
