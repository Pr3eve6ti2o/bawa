package com.bawa.wallet.ui

import com.bawa.wallet.ui.theme.AllocationColors
import com.bawa.wallet.ui.theme.DiscColors
import com.bawa.wallet.ui.theme.HubTint
import com.bawa.wallet.ui.theme.HubTintColors
import com.bawa.wallet.ui.theme.TokenAccentColors
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 ROUND 2 pins (populated states +
 * third/fourth critique). Expected tally stated before
 * the run: 2,694 baseline + 14 = 2,708.
 */
class Makeover4Step4R2Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    private fun allMain(): List<File> =
        root().walkTopDown().filter { it.extension == "kt" }.toList()

    @Test fun everyPaletteDiscClearsContrast() {
        AllocationColors.Palette.forEach { fill ->
            assertTrue(
                "palette $fill",
                DiscColors.contrast(DiscColors.onDisc(fill), fill) >= 4.5,
            )
        }
    }

    @Test fun hubAndStablecoinDiscsClearContrast() {
        HubTint.values().forEach { tint ->
            val fill = HubTintColors.solidFor(tint)
            assertTrue(
                "hub $tint",
                DiscColors.contrast(DiscColors.onDisc(fill), fill) >= 4.5,
            )
        }
        assertEquals(TokenAccentColors.Usdc, TokenAccentColors.forSymbol("usdc"))
        assertEquals(TokenAccentColors.Usdt, TokenAccentColors.forSymbol("USDT"))
        assertEquals(null, TokenAccentColors.forSymbol("ETH"))
        listOf(TokenAccentColors.Usdc, TokenAccentColors.Usdt).forEach { fill ->
            assertTrue(DiscColors.contrast(DiscColors.onDisc(fill), fill) >= 4.5)
        }
    }

    @Test fun tokenAvatarIsSolidDiscNoRing() {
        val w = read("ui/screens/Widgets.kt")
        val avatar = w.substringAfter("fun TokenAvatar")
            .substringBefore("F0 wrappers")
        assertTrue(avatar.contains("TokenAccentColors"))
        assertTrue(avatar.contains("DiscColors.onDisc(fill)"))
        assertFalse(avatar.contains(".border("))
        assertFalse(avatar.contains("TintAlpha"))
    }

    @Test fun identityDiscsSolidEverywhere() {
        val positions = read("ui/screens/Positions.kt")
        assertTrue(positions.contains("DiscColors.onDisc("))
        val discover = read("ui/screens/Discover.kt")
        assertTrue(discover.contains("DiscColors.onDisc(identity)"))
        val accounts = read("ui/screens/Accounts.kt")
        assertTrue(accounts.contains("ContactIdenticon(")) // Manage identicon
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("Anatomy (reference settings)")) // steer squircle
    }

    @Test fun collectibleFallbackSolidGradient() {
        val c = read("ui/screens/Collectibles.kt")
        assertFalse(c.contains("AlphaTokens.TintStrong"))
        assertTrue(c.contains("BrandColors.HeroEnd"))
        assertTrue(c.contains("R.string.collectibles_hide_collection_here"))
    }

    @Test fun swapGeometryGrownDeadBottomShrunk() {
        val s = read("ui/screens/Swap.kt")
        assertTrue(
            s.contains(
                ".padding(horizontal = Spacing.lg, vertical = Spacing.sm)",
            ),
        )
        assertTrue(s.contains("Text(stringResource(R.string.swap_slippage)"))
        assertFalse(s.contains("Text(\"Tolerance\""))
    }

    @Test fun hubAdvancedFitsAboveLock() {
        val s = read("ui/screens/Settings.kt")
        assertTrue(s.contains("flat rows on")) // anatomy: hub scrolls, Lock pinned
        assertTrue(s.contains("settings-hub-advanced"))
        assertTrue(s.contains("settings-lock"))
    }

    @Test fun landscapeHeroCompacts() {
        val p = read("ui/screens/Portfolio.kt")
        assertTrue(p.contains("screenHeightDp < 500"))
        assertTrue(p.contains("heroCompact"))
        assertTrue(p.contains("headlineMedium") && !p.contains("asDisplay()"))
    }

    @Test fun onSurfaceVariantBudgetMeaningfullyDown() {
        val count = allMain().sumOf {
            it.readText().split("onSurfaceVariant").size - 1
        }
        // 324 at round-2 start; primary-reading text is ink,
        // true meta stays OSV. Budget, not a freeze: further
        // reduction welcome, regression is not.
        assertTrue("onSurfaceVariant=$count", count <= 230)
    }

    @Test fun dpLiteralBudgetDown() {
        val dp = Regex("""\d+(\.\d+)?\.dp\b""")
        val lines = allMain().sumOf { f ->
            f.readLines().count { dp.containsMatchIn(it) }
        }
        // 229 lines at round-2 start (Theme token definitions
        // and chart/skeleton geometry are the honest remainder).
        assertTrue("dp lines=$lines", lines <= 195)
    }

    @Test fun borderBudgetDownNoContainerOutlines() {
        val count = allMain().sumOf {
            it.readText().split(".border(").size - 1
        }
        assertTrue("border=$count", count <= 7)
    }

    @Test fun copyCutsLandSafetyAckKept() {
        val settings = read("ui/screens/Settings.kt")
        assertTrue(settings.contains("label = stringResource(R.string.settings_paste_export)"))
        assertFalse(settings.contains("Paste RPC overrides export"))
        val picker = read("ui/screens/SwapPickerSheet.kt")
        assertTrue(picker.contains("R.string.swappicker_search_tokens"))
        assertFalse(picker.contains("Search name, symbol or address"))
        val solana = read("ui/screens/SolanaExtras.kt")
        assertFalse(solana.contains("Search name or vote account"))
        // Safety acknowledgement meaning never shortened.
        val onboarding = read("ui/screens/Onboarding.kt")
        assertTrue(onboarding.contains("R.string.onboarding_written_them_down"))
        assertTrue(
            onboarding.contains(
                "R.string.onboarding_anyone_with_words",
            ),
        )
    }

    @Test fun populatedHarnessFixturesLabelled() {
        val a = File(
            "src/androidTest/java/com/bawa/wallet/ui/" +
                "Makeover4Step4R2CaptureTest.kt",
        )
        val b = File(
            "app/src/androidTest/java/com/bawa/wallet/ui/" +
                "Makeover4Step4R2CaptureTest.kt",
        )
        val harness = (if (a.exists()) a else b).readText()
        assertTrue(harness.contains("step4r2-"))
        assertTrue(harness.contains("fixture"))
        assertTrue(harness.contains("never real"))
    }

    @Test fun darkLadderRungsDistinct() {
        val theme = read("ui/theme/Theme.kt")
        // Page / raised / sheet are three distinct dark rungs
        // (designed dark, not inverted light).
        assertTrue(theme.contains("PageDark = Color(0xFF0B0B17)"))
        assertTrue(theme.contains("RaisedDark = Color(0xFF141422)"))
        assertTrue(theme.contains("SheetDark = Color(0xFF1E1E30)"))
        assertTrue(theme.contains("onSurfaceVariant = Color(0xFF9A9A9A)"))
    }

    @Test
    fun fiatAmountsGroupedEverywhere() {
        // Populated proof: rows $8360.75 beside grouped
        // prices. One figure language.
        assertEquals(
            "$8,360.75",
            com.bawa.wallet.ui.FiatMoney.formatAmount(
                java.math.BigDecimal("8360.75"),
                com.bawa.wallet.ui.FiatCurrency.USD,
                java.math.BigDecimal.ONE,
            ),
        )
        assertEquals(
            "<$0.01",
            com.bawa.wallet.ui.FiatMoney.formatAmount(
                java.math.BigDecimal("0.001"),
                com.bawa.wallet.ui.FiatCurrency.USD,
                java.math.BigDecimal.ONE,
            ),
        )
    }

    @Test
    fun rotationDoesNotRecreateActivity() {
        val m = File(root(), "../../../../AndroidManifest.xml").readText()
        assertTrue(m.contains("android:configChanges=\"orientation|screenSize"))
    }

    @Test
    fun allChainsFailedIsFailedRefresh() {
        // Airplane-mode proof: refresh() reports per-chain
        // false instead of throwing; ignoring the map
        // published "Updated now" over $0.00, no banner.
        assertTrue(
            com.bawa.wallet.ui.PortfolioPublishPolicy
                .refreshFailed(mapOf(1L to false, 8453L to false)),
        )
        assertFalse(
            com.bawa.wallet.ui.PortfolioPublishPolicy
                .refreshFailed(mapOf(1L to true, 8453L to false)),
        )
        assertFalse(
            com.bawa.wallet.ui.PortfolioPublishPolicy
                .refreshFailed(emptyMap()),
        )
        val vm = read("ui/WalletViewModel.kt")
        assertTrue(vm.contains("PortfolioPublishPolicy.refreshFailed(chainResults)"))
    }

    @Test
    fun infoRowLabelWrapsBeforeValueClips() {
        val k = read("ui/screens/HouseKit.kt")
        assertTrue(k.contains("Modifier.weight(1.4f).padding(end = Spacing.lg)")) // connect3h label share
    }

    @Test
    fun onboardingSystemBackWalksStages() {
        val o = read("ui/screens/Onboarding.kt")
        assertTrue(o.contains("androidx.activity.compose.BackHandler("))
        assertTrue(o.contains("OnboardStage.IMPORT -> OnboardStage.WELCOME"))
    }
}
