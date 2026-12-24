package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.ChangePill
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * G6: the token pass made visible — the change pill renders in
 * both directions, and the theme's divider role is no longer
 * the surface role it used to borrow (the #1F2026-on-#0C0D10
 * near-invisible divider), with surface3 distinct from
 * surface. The exact hexes are pinned in the JVM
 * DesignTokenTest.
 */
class G6DesignTokensTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pillsRenderAndDividerRoleIsDistinct() {
        var divider by mutableStateOf(Color.Unspecified)
        var surfaceVariant by mutableStateOf(Color.Unspecified)
        var surface3 by mutableStateOf(Color.Unspecified)
        var surface by mutableStateOf(Color.Unspecified)
        rule.setContent {
            BawaWalletTheme {
                val scheme = MaterialTheme.colorScheme
                androidx.compose.runtime.SideEffect {
                    divider = scheme.outlineVariant
                    surfaceVariant = scheme.surfaceVariant
                    surface3 = scheme.surfaceContainer
                    surface = scheme.surface
                }
                Surface {
                    Column(Modifier.padding(16.dp)) {
                        ChangePill(BigDecimal("2.34"))
                        ChangePill(BigDecimal("-1.20"))
                    }
                }
            }
        }
        rule.onNodeWithText("▲ +2.34%", substring = true).assertIsDisplayed()
        rule.onNodeWithText("▼ -1.20%", substring = true).assertIsDisplayed()
        assertNotEquals(surfaceVariant, divider)
        assertNotEquals(surface, surface3)
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "g6-change-pills.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
