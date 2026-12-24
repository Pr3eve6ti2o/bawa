package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * MAKEOVER III B6 settings pins: one-kit migration in the
 * section files, Widget rule exact (hidden default,
 * enable = visible section, disable = removed), security
 * toggles/gates/step-up/price-impact warnings intact,
 * Lock pinned reachable.
 */
class Makeover3B6Test {

    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private val sectionFiles = listOf(
        "ui/screens/Settings.kt", "ui/screens/Licences.kt",
        "ui/screens/ChainDirectoryPicker.kt",
    )

    @Test fun sectionsHaveNoRawButtonsWrappersDpOrAlphaLiterals() {
        val raw = Regex("""(?<![A-Za-z.])(Button|TextButton|OutlinedButton|IconButton|FilterChip)\(""")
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
        }
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("HouseTopBar("))
        assertTrue(settings.contains("HouseGroupCard("))
        assertTrue(settings.contains("\"settings-lock\""))
        assertTrue(settings.contains("vm.lockNow()"))
        // Pastel hub discs retired: no tint cycle on the hub.
        assertFalse(settings.contains("tintFor("))
        assertFalse(settings.contains("WidgetFeatureFrame"))
    }

    @Test fun securityGatesStayExact() {
        val settings = read("ui/screens/Settings.kt")
        // No extras section or toggles remain.
        assertFalse(settings.contains("setWidgetFeature"))
        assertFalse(settings.contains("widget-feature-"))
        // Defense toggles + price-impact ceiling intact.
        listOf(
            "defense-screening", "defense-calldata",
            "defense-relationship", "defense-allowlist",
            "impact-ceiling-", "stepup-enabled",
            "stepup-every-send", "stepup-daily-cap",
        ).forEach { assertTrue(settings.contains(it)) }
        assertTrue(settings.contains("IMPACT_CEILING_STOPS"))
        assertTrue(
            settings.contains(
                "settings_block_any_swap_whose_price_impact_is_above_this_swaps_at_50",
            ),
        )
        // Reveal funnel: scam gate, warning, password verify.
        assertTrue(settings.contains("ScamGateContent("))
        assertTrue(settings.contains("PhraseWarningContent("))
        assertTrue(settings.contains("vm.verifyPassword("))
    }

    @Test fun licencesStayVerbatim() {
        val licences = read("ui/screens/Licences.kt")
        assertTrue(licences.contains("LicencesPolicy.ENTRIES"))
        assertTrue(licences.contains("entry.licenceName"))
    }
}
