package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * B14 evidence: captures the real SendReviewContent composition
 * (balance-change headline, recipient relationship banner, fiat-first
 * fee, native total) to a PNG in the app's external files dir.
 */
class B14SendReviewTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun captureSendReview() {
        rule.setContent {
            BawaWalletTheme {
                Column(modifier = Modifier.padding(16.dp)) {
                    SendReviewContent(
                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                        amountText = "0.5000 ETH",
                        amountUsdText = "$1,542.33",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH · ≈ $1.29",
                        totalText = "0.50042 ETH · ≈ $1,543.62",
                        relationshipText = "First time sending to this address.",
                        relationshipLevel = ScreenLevel.CAUTION,
                        screen = null,
                        nonce = BigInteger.valueOf(7),
                    )
                }
            }
        }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "b14-send-review.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
