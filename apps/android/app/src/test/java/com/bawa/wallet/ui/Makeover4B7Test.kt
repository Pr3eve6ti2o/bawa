package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV B7 pins (§38 sheets/dialogs/states, §39 kit
 * final, §40 widgets/shortcuts/notifications). Each test
 * asserts the mechanism B7 shipped, so a relapse to text
 * confirms, bare states, raw menus or pre-F0 widget hexes
 * fails here. Expected tally stated before the run:
 * 2,664 baseline + 8 = 2,672.
 */
class Makeover4B7Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun res(): File {
        val a = File("src/main/res")
        val b = File("app/src/main/res")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun dialogConfirmIsFilledDestructiveIsFilledError() {
        val kit = read("ui/screens/HouseKit.kt")
        // Destructive primary = error fill + onError ink.
        assertTrue(kit.contains("destructive: Boolean = false"))
        assertTrue(kit.contains("MaterialTheme.colorScheme.error"))
        assertTrue(kit.contains("MaterialTheme.colorScheme.onError"))
        // Callers: filled confirm, text dismiss.
        val appRoot = read("ui/AppRoot.kt")
        assertTrue(appRoot.contains("HousePrimaryButton("))
        val shot = read("ui/ScreenshotDetection.kt")
        assertTrue(shot.contains("HousePrimaryButton(label = \"I understand\""))
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("destructive = true,\n                                fillWidth = false,"))
        // Safety interstitial keeps the SAFE action filled:
        // Cancel is the primary, the dangerous verb stays
        // destructive text (emphasis never pushes the risk).
        val swap = read("ui/screens/SwapPickerSheet.kt")
        assertTrue(swap.contains("label = stringResource(R.string.swappicker_use_unverified_token)"))
        assertTrue(swap.contains("label = stringResource(R.string.common_cancel)"))
    }

    @Test fun everyStatePanelCarriesArt() {
        val kit = read("ui/screens/HouseKit.kt")
        // No-art callers get the spectacles default scene;
        // explicit scenes are untouched.
        assertTrue(kit.contains("art: (@Composable () -> Unit)? = null"))
        assertTrue(kit.contains("EmptyStateArt("))
        assertTrue(kit.contains("EmptyScene.BALANCE"))
        assertTrue(kit.contains("SizeTokens.EmptyArtSmall"))
        assertTrue(kit.contains("SizeTokens.IconDisc"))
    }

    @Test fun snackbarIsInversePillLikeCopyToast() {
        val kit = read("ui/screens/HouseKit.kt")
        val host = kit.substringAfter("fun HouseSnackbarHost")
            .substringBefore("fun HouseMenu")
        assertTrue(host.contains("shapes.extraLarge"))
        assertTrue(host.contains("inverseSurface"))
        assertTrue(host.contains("CheckOutline"))
        assertTrue(host.contains("performAction()"))
        val toast = read("ui/DesignF4.kt")
        assertTrue(toast.contains("shapes.extraLarge"))
        assertTrue(toast.contains("inverseSurface"))
    }

    @Test fun menusRouteThroughHouseMenu() {
        // No raw DropdownMenu outside the kit.
        val offenders = root().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.name != "HouseKit.kt" }
            .filter {
                val text = it.readText()
                text.contains("DropdownMenu(") ||
                    text.contains("DropdownMenuItem(")
            }
            .map { it.name }
            .toList()
        assertTrue("raw menus: $offenders", offenders.isEmpty())
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("fun HouseMenu("))
        assertTrue(kit.contains("fun HouseMenuItem("))
        assertTrue(kit.contains("containerColor = MaterialTheme.colorScheme.surface"))
    }

    @Test fun bannerAndSelectorTakeControlRadius() {
        val kit = read("ui/screens/HouseKit.kt")
        val selector = kit.substringAfter("fun HouseSelectorRow")
            .substringBefore("fun HousePickerField")
        assertTrue(selector.contains("shapes.medium")) // anatomy grey panel
        val banner = kit.substringAfter("fun HouseBanner")
            .substringBefore("fun HouseStateBlock")
        assertTrue(banner.contains("shapes.small"))
        // Group cards keep the group radius.
        assertTrue(kit.contains("fun HouseGroupCard"))
    }

    @Test fun navSelectionPillIsContainerSameIcon() {
        // AUDIT NOTE (15 Dec 2026): Bawa directed nav
        // icons stay the same when selected, superseding
        // B7 §39's solid primary pill + onPrimary glyph.
        // Selection is now the primaryContainer pill +
        // label emphasis; the icon glyph and tint are
        // identical in both states. Pin updated to the
        // new species, not loosened.
        val appRoot = read("ui/AppRoot.kt")
        assertTrue(
            appRoot.contains(
                "indicatorColor = MaterialTheme.colorScheme.primaryContainer,",
            ),
        )
        assertTrue(
            appRoot.contains(
                "selectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,",
            ),
        )
        assertFalse(
            appRoot.contains(
                "indicatorColor = MaterialTheme.colorScheme.primary,",
            ),
        )
    }

    @Test fun homeScreenWidgetRemovedEntirely() {
        // RETEST10H SA-10: extras removed entirely (Bawa
        // 15 Dec) — no provider, layout, toggle or cache.
        assertFalse(File(res(), "layout/widget_portfolio.xml").exists())
        assertFalse(File(res(), "xml/widget_portfolio_info.xml").exists())
        val manifest = File(res(), "../AndroidManifest.xml").readText()
        assertFalse(manifest.contains("PortfolioWidgetProvider"))
        val settings = read("ui/screens/Settings.kt")
        assertFalse(settings.contains("privacy-widget-figures"))
    }

    @Test fun shortcutsAndNotificationsKeepHouseSpecies() {
        val shortcuts = File(res(), "xml/shortcuts.xml").readText()
        assertTrue(shortcuts.contains("shortcut_target"))
        listOf("send", "receive", "swap", "scan").forEach { name ->
            assertTrue(
                File(res(), "drawable/ic_shortcut_$name.xml").exists(),
            )
        }
        // Notifications: brand colour, tap intent, immutable.
        val settle = read("data/SettleObserver.kt")
        assertTrue(settle.contains("R.color.brand_primary"))
        assertTrue(settle.contains("setContentIntent"))
        assertTrue(settle.contains("FLAG_IMMUTABLE"))
    }
}
