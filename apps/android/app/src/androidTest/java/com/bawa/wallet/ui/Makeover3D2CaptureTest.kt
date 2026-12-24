package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.positions.PositionsSnapshot
import com.bawa.wallet.positions.ProtocolOutcome
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.DiscoverContent
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.PositionsContent
import com.bawa.wallet.ui.screens.SkeletonHistoryRows
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigInteger

/**
 * MAKEOVER III Step 4 D2 dark/light fixture captures (test
 * code only): the B3 dark leg exits the app before its
 * captures (no compose hierarchy — not auto-lock), so dark
 * grammar for Activity/Collectibles/Positions/Approvals is
 * proven here at phone size with fixture data, plus light
 * DApps for the per-dapp discs. No real keys/signing.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D2CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D2", "SAVED $name ${file.length()}B")
    }

    private fun phone(
        dark: Boolean,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    @Test
    fun captureActivityDark() {
        phone(dark = true) {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                HouseTopBar(title = "Activity", onBack = {})
                HouseSearchField(
                    value = "", onValueChange = {},
                    placeholder = "Search activity",
                )
                SkeletonHistoryRows()
            }
        }
        save("after-d2-activity-dark.png")
    }

    @Test
    fun capturePositionsEmptyDark() {
        phone(dark = true) {
            PositionsContent(
                snapshot = PositionsSnapshot(
                    blockNumber = 21_000_000,
                    readAtMillis = System.currentTimeMillis(),
                    aave = ProtocolOutcome.Empty,
                    lido = ProtocolOutcome.Empty,
                    uniswap = ProtocolOutcome.Empty,
                    trackedWrappers = emptyList(),
                ),
                loading = false,
                hideBalances = false,
                fiatDisplay = FiatDisplay.USD_ONLY,
                onBack = {},
                onRetry = {},
            )
        }
        save("after-d2-positions-dark.png")
    }

    @Test
    fun captureApprovalsDark() {
        val unlimited = ApprovalEntry(
            chainId = 1,
            tokenContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            tokenName = "USD Coin",
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
            spenderLabel = "LI.FI Diamond",
            allowance = BigInteger.ONE.shiftLeft(256) - BigInteger.ONE,
            unlimited = true,
        )
        phone(dark = true) {
            ApprovalsContent(
                chain = Chain.ETHEREUM,
                entries = listOf(unlimited),
                scanning = false,
                confirming = null,
                busy = false,
                message = null,
                onChain = {},
                onAskRevoke = {},
                onCancelRevoke = {},
                onConfirmRevoke = {},
                onRescan = {},
                onBack = {},
            )
        }
        save("after-d2-approvals-dark.png")
    }

    @Test
    fun captureCollectiblesDark() {
        fun nft(id: String) = NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = id,
            name = "Seal #$id",
            imageUrl = null,
            collectionName = "Harbour Seals",
            collectionSymbol = "SEAL",
            tokenType = "ERC-721",
            description = "A harbour seal, example fixture.",
            attributes = emptyList(),
        )
        phone(dark = true) {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                CollectiblesSegmentContent(
                    sections = listOf(
                        Chain.ETHEREUM to WalletViewModel.NftUiState(
                            chainId = 1,
                            collections = NftService.group(
                                listOf(nft("7"), nft("8")),
                            ),
                        ),
                    ),
                    query = "",
                    onQuery = {},
                    onOpenItem = { _, _ -> },
                )
            }
        }
        save("after-d2-collectibles-dark.png")
    }

    @Test
    fun captureDappsLight() {
        phone(dark = false) {
            DiscoverContent(
                onBack = {}, onScan = {},
            )
        }
        save("after-d2-dapps-light.png")
    }
}
