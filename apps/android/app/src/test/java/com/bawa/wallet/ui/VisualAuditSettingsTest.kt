package com.bawa.wallet.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** RETEST10H VA-09/32/33/39/40 — doorway seam, About/
 *  Advanced, Security, Currency/Appearance, Add token. */
class VisualAuditSettingsTest {

    private fun read(path: String): String {
        val roots = listOf(
            File("app/src/main/java/com/bawa/wallet"),
            File("src/main/java/com/bawa/wallet"),
            File("../app/src/main/java/com/bawa/wallet"),
        )
        return File(roots.first { it.isDirectory }, path).readText()
    }

    private val settings get() = read("ui/screens/Settings.kt")
    private val about get() = read("ui/screens/About.kt")
    private val onboarding get() = read("ui/screens/Onboarding.kt")
    private val addToken get() = read("ui/screens/AddToken.kt")

    @Test fun va09HeroFadesIntoPageGround() {
        assertTrue(onboarding.contains("1.0f to MaterialTheme.colorScheme.background"))
        assertTrue(onboarding.contains("fun DoorwayHero"))
    }

    // Superseded 16 Dec 2026 (CORRECTION-PLAN §3): About
    // matches the reference anatomy — package row shown,
    // plain icons, no card/discs/dividers/chevrons.
    @Test fun aboutMatchesReferenceAnatomy() {
        assertFalse(about.contains("filter { it.id != \"package\" }"))
        assertFalse(about.contains("HouseGroupCard"))
        assertFalse(about.contains("SettingsIconDisc"))
        assertFalse(about.contains("HorizontalDivider"))
        assertFalse(about.contains("ChevronRight"))
        assertFalse(about.contains("PasteOutline"))
        assertTrue(about.contains("\"package\" -> AppIcons.ShareOutline"))
        assertTrue(about.contains("\"licences\" -> AppIcons.CheckBadge"))
        assertTrue(about.contains("testTag(\"about-\${entry.id}\")"))
    }

    @Test fun va32AdvancedIsDeveloperDetailOnly() {
        assertTrue(settings.contains("HouseSectionLabel(stringResource(R.string.settings_developer_details))"))
        assertTrue(settings.contains("filter { it.label !in setOf(\"App\", \"Version\") }"))
        assertTrue(settings.contains("R.string.settings_app_package"))
        assertTrue(settings.contains("R.string.settings_build_type"))
        assertTrue(settings.contains("substringBefore(\" (\")"))
        assertTrue(settings.contains("R.string.settings_no_account_needed"))
        assertFalse(settings.contains("settings_no_api_keys_needed"))
        // Tags kept for the licences route / section.
        assertTrue(settings.contains("testTag(\"about-section\")"))
        assertTrue(settings.contains("testTag = \"about-licences\""))
    }

    @Test fun va33SecurityPlainNamesOneLineSubs() {
        // Plain names live in localised resources (17 Dec fix).
        assertTrue(settings.contains("R.string.settings_address_token_checks"))
        assertTrue(settings.contains("R.string.settings_swap_instruction_check"))
        assertTrue(settings.contains("settings_checks_swap_calldata"))
        assertFalse(settings.contains("(EVM)\""))
        // Gate tags unchanged.
        listOf(
            "defense-screening", "defense-calldata",
            "defense-relationship", "defense-allowlist",
        ).forEach { assertTrue(settings.contains("tag = \"$it\"")) }
    }

    @Test fun va33ImpactSegmentedAllPills() {
        assertTrue(settings.contains("R.string.settings_price_impact_ceiling"))
        assertTrue(settings.contains("settings_block_any_swap_whose_price_impact"))
        assertTrue(settings.contains("testTag(\"impact-ceiling-\$pct\")"))
        assertTrue(settings.contains("SegmentColors.ActivePill")) // VA-15 batch6 convergence
    }

    @Test fun va39CurrencyCheckMarkNoDuplicatedSymbol() {
        assertTrue(settings.contains("value = if (currency == fiatCurrency) \"✓\" else null"))
        assertFalse(settings.contains("· Selected"))
        assertTrue(settings.contains("testTag = \"currency-\${currency.code}\""))
    }

    @Test fun va39AppearanceNoMoonFeedbackInAdvancedClearRing() {
        assertFalse(settings.contains("ThemeMorphIcon("))
        val advanced = settings.substringAfter("fun AdvancedSettingsContent")
        assertTrue(advanced.contains("HouseSectionLabel(stringResource(R.string.settings_feedback))")) // SA-01
        assertTrue(advanced.contains("tag = \"feedback-reduce-motion\""))
        assertTrue(advanced.contains("tag = \"feedback-success-sound\""))
        assertTrue(settings.contains("SizeTokens.RingStroke * 2"))
    }

    @Test fun va40AddTokenWarningShorterFactKept() {
        // SA-01 batch10: keys wired, EN copy verbatim in I18nSliceTest.
        assertTrue(addToken.contains("R.string.addtoken_names_faked_contract"))
        assertTrue(addToken.contains("R.string.addtoken_names_faked_mint"))
        assertFalse(addToken.contains("Anyone can create a token with any name"))
        // Gate tags unchanged.
        assertTrue(addToken.contains("testTag = \"addtoken-add\""))
        assertTrue(addToken.contains("testTag = \"addtoken-screen-ack\""))
    }
}
