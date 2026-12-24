package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/** RETEST10H captures: About + Manage wallet, Light/Dark/Night. */
class Retest10hCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    @OptIn(ExperimentalTestApi::class)
    private fun save(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val accounts = listOf(
        AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
        AccountUi(1, "Account 2", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
        AccountUi(2, "Trading", "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"),
    )
    private val netWorth = NetWorthPolicy.Combined(
        rows = listOf(
            NetWorthPolicy.Row(0, "Account 1", accounts[0].address, false, true, BigDecimal("0.71"), 0),
            NetWorthPolicy.Row(1, "Account 2", accounts[1].address, true, true, BigDecimal("0.001"), 0),
            NetWorthPolicy.Row(2, "Trading", accounts[2].address, false, false, null, 0),
        ),
        combinedUsd = BigDecimal("0.711"),
        includedAccounts = 2,
        totalAccounts = 3,
        unpricedHoldings = 0,
        includesCurrentNonEvm = false,
    )

    @Test
    fun captureAboutDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(Modifier.size(412.dp, 915.dp)) {
                    AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
                }
            }
        }
        save("r10-about-dark.png")
    }

    @Test
    fun captureAboutLight() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(Modifier.size(412.dp, 915.dp)) {
                    AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
                }
            }
        }
        save("r10-about-light.png")
    }

    @Test
    fun captureManageLight() {
        rule.setContent {
            BawaWalletTheme(darkTheme = false) {
                Surface(Modifier.size(412.dp, 915.dp)) {
                    AccountsContent(
                        accounts = accounts,
                        selectedIndex = 1,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        netWorth = netWorth,
                    )
                }
            }
        }
        save("r10-manage-light.png")
    }

    @Test
    fun captureManageDark() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(Modifier.size(412.dp, 915.dp)) {
                    AccountsContent(
                        accounts = accounts,
                        selectedIndex = 1,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        netWorth = netWorth,
                    )
                }
            }
        }
        save("r10-manage-dark.png")
    }

    @Test
    fun captureManageNight() {
        rule.setContent {
            BawaWalletTheme(darkTheme = true, nightTheme = true) {
                Surface(Modifier.size(412.dp, 915.dp)) {
                    AccountsContent(
                        accounts = accounts,
                        selectedIndex = 1,
                        onSelect = {},
                        onAdd = {},
                        onRename = { _, _ -> },
                        onBack = {},
                        netWorth = netWorth,
                    )
                }
            }
        }
        save("r10-manage-night.png")
    }
}
