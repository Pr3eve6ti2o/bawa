package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream


// F5 (DL-209): split from B21AccountsTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

class B21AccountsCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureAccounts() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    AccountsContent(
                        accounts = listOf(
                            AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
                            AccountUi(1, "Trading", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
                        ),
                        selectedIndex = 0,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                    )
                }
            }
        }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "b21-accounts-content.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
