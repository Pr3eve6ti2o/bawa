package com.bawa.wallet.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Reference-shape About (16 Dec 2026, CORRECTION-PLAN §3):
 * the five real rows render under their stable tags, only
 * Security & privacy and License navigate, and no
 * invented row (Discord/Telegram/Translators/Source code)
 * is present. Package/version values are read from the
 * installed package, so their exact text is pinned in
 * AboutPolicyTest, not here.
 */
class AboutScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val rowIds = listOf(
        "app", "package", "custody", "security", "licences",
    )

    @Test
    fun rowsRenderAndOnlyExistingSurfacesNavigate() {
        var securityClicks = 0
        var licenceClicks = 0
        rule.setContent {
            BawaWalletTheme {
                AboutScreen(
                    onBack = {},
                    onSecurity = { securityClicks++ },
                    onLicences = { licenceClicks++ },
                )
            }
        }
        rule.onNodeWithTag("about-screen").assertIsDisplayed()
        rowIds.forEach { id ->
            rule.onNodeWithTag("about-$id").performScrollTo()
                .assertIsDisplayed()
        }
        // Fact rows are not clickable; navigating rows are.
        listOf("app", "package", "custody").forEach { id ->
            rule.onNodeWithTag("about-$id").assertHasNoClickAction()
        }
        rule.onNodeWithTag("about-security").assertHasClickAction()
        rule.onNodeWithTag("about-licences").assertHasClickAction()

        // Titles, exactly as the reference-shaped rows carry
        // them (unmerged: navigating rows merge semantics).
        listOf(
            "Bawa wallet",
            "Package name",
            "Self-custody multichain wallet",
            "Security & privacy",
            "License",
        ).forEach { title ->
            assertTrue(
                "missing About title: $title",
                rule.onAllNodesWithText(title, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        }
        listOf("Discord", "Telegram", "Translators", "Source code")
            .forEach { forbidden ->
                assertTrue(
                    "About must not carry $forbidden",
                    rule.onAllNodesWithText(
                        forbidden, substring = true, useUnmergedTree = true,
                    ).fetchSemanticsNodes().isEmpty(),
                )
            }

        rule.onNodeWithTag("about-security").performScrollTo()
            .performClick()
        rule.onNodeWithTag("about-licences").performScrollTo()
            .performClick()
        assertEquals(1, securityClicks)
        assertEquals(1, licenceClicks)
    }

    @Test
    fun rowsSurviveLargeFont() {
        rule.setContent {
            BawaWalletTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = density.density,
                        fontScale = 1.5f,
                    ),
                ) {
                    AboutScreen(
                        onBack = {},
                        onSecurity = {},
                        onLicences = {},
                    )
                }
            }
        }
        rowIds.forEach { id ->
            rule.onNodeWithTag("about-$id").performScrollTo()
                .assertIsDisplayed()
        }
    }
}
