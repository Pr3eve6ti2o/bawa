package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftHideKey
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.OnboardingScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

// F5 (DL-209): split from DU8OnboardingCollectiblesTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

internal fun du8SaveCapture(rule: androidx.compose.ui.test.junit4.ComposeTestRule, name: String) {
    val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
    val dir = InstrumentationRegistry.getInstrumentation()
        .targetContext.getExternalFilesDir(null)
    FileOutputStream(File(dir, name)).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}
