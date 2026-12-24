package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.chains.ChainDirectory
import com.bawa.wallet.ui.screens.ChainDirectoryPicker
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G31 / W4-14 — the chain directory picker: captures in both
 * themes and the pick behaviour (search narrows, a tap
 * returns the entry the B25 form then prefills from — the
 * prefill mapping itself is pinned by ChainDirectoryTest).
 */
@OptIn(ExperimentalTestApi::class)
class G31DirectoryHarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(bitmap: Bitmap, name: String) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun pickerLightAndPick() {
        var picked: ChainDirectory.Entry? = null
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 780.dp)) {
                    ChainDirectoryPicker(onPick = { picked = it })
                }
            }
        }
        rule.onNodeWithTag("net-directory").assertExists()
        rule.onNodeWithTag("net-directory-1").assertDoesNotExist() // Ethereum is built in — never listed
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-directory-light.png")
        rule.onNodeWithTag("net-directory-search").performTextInput("celo")
        rule.onNodeWithTag("net-directory-42220").performClick()
        assertEquals(42220L, picked?.chainId)
        assertEquals("Celo", picked?.name)
    }

    @Test
    fun pickerDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(Modifier.size(360.dp, 780.dp)) {
                    ChainDirectoryPicker(onPick = {})
                }
            }
        }
        rule.onNodeWithTag("net-directory").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-directory-dark.png")
    }
}
