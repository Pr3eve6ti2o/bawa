package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B6 settings pins (§31 hub, §32 security +
 * Widget, §33 appearance/currency, §34 networks, §35
 * advanced/licences, §30 alerts, §36 gas, §37 paper):
 * identity/group/state composition mechanisms so the flat
 * layout cannot relapse. Gates, warnings, tags and
 * handlers unchanged; presentation only, plus recorded
 * two-step destructive confirms (custom-network Remove,
 * alert Delete).
 */
class Makeover4B6Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun hubIdentityDiscsSolidLock() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("\"settings-hub-identity\""))
        assertTrue(settings.contains("Anatomy (reference settings)")) // steer: flat identity, no gradient
        assertTrue(settings.contains("fun SettingsIconDisc(")) // public for More, Makeover V
        assertTrue(settings.contains("\"settings-lock\""))
        assertFalse(settings.contains("hubRowVisible"))
    }

    @Test fun securityGroupsAndWarnings() {
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("widget-feature-"))
        // Safety warnings verbatim, un-folded.
        assertTrue(settings.contains("settings_block_any_swap_whose_price_impact_is_above_this_swaps_at_50"))
        assertTrue(settings.contains("PhraseWarningContent("))
    }

    @Test fun appearancePreviewsCurrencyDiscs() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("\"appearance-choice-pill\""))
        assertTrue(settings.contains("\"appearance-mode-\""))
        assertTrue(settings.contains("DepthColors.PageLight"))
        assertTrue(settings.contains("DepthColors.PageDark"))
        assertTrue(settings.contains("\"currency-choice-pill\""))
        assertTrue(settings.contains("vm.setAppearanceMode(mode)"))
        assertTrue(settings.contains("vm.setFiatCurrency(currency)"))
    }

    @Test fun networksGroupedTwoStepRemove() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("\"net-remove-"))
        assertTrue(settings.contains("confirmingRemove"))
        assertTrue(settings.contains("vm.removeCustomNetwork(chain.chainId)"))
        assertTrue(settings.contains("\"rpc-override-"))
        val picker = read("ui/screens/ChainDirectoryPicker.kt")
        assertTrue(picker.contains("HouseGroupCard("))
        assertTrue(picker.contains("\"net-directory-search\""))
    }

    @Test fun advancedHeroLicencePills() {
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("settings_no_api_keys_needed"))
        assertTrue(settings.contains("\"about-licences\""))
        val licences = read("ui/screens/Licences.kt")
        // Wave6: pill wraps long licence names.
        assertTrue(licences.contains("HouseStatusPill(text = entry.licenceName, wrapLabel = true)"))
        assertTrue(licences.contains("LicencesPolicy.testTagFor(entry)"))
    }






}
