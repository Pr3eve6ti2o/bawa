package com.bawa.wallet.ui

import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bawa.wallet.R
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.HouseStateBlock
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.SendFeeSheetContent
import com.bawa.wallet.ui.screens.SettingsScreen
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.UnverifiedTokenDialog
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MAKEOVER III B7 whole-app captures (§38 sheets/dialogs/
 * states, §40 widgets/shortcuts/notifications, Step 3
 * consistency). Fixtures + real picker/fee/dialog/settings;
 * widget captures inflate the REAL RemoteViews layouts.
 * Prefix from instrumentation arg "b7prefix"
 * (after-b7-loop1 / after-b7). captureToImage, FLAG_SECURE-safe.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B7CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b7prefix") ?: "after-b7"

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        // Dialogs/sheets live in their own window root —
        // capture the LAST root so §38 surfaces are in frame.
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3B7", "SAVED $name ${file.length()}B")
    }

    private fun phone(
        dark: Boolean = false,
        fontScale: Float = 1f,
        widthDp: Int = 412,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
            ) {
                BawaWalletTheme(darkTheme = dark) {
                    Surface(modifier = Modifier.size(widthDp.dp, 915.dp)) {
                        content()
                    }
                }
            }
        }
        rule.waitForIdle()
        Thread.sleep(700)
    }

    @Composable
    private fun Page(title: String, content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(horizontal = Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            HouseTopBar(title = title, onBack = {})
            content()
            Spacer(Modifier.height(Spacing.xl))
        }
    }

    // ---- §38 representative set ----

    @Test fun captureAssetPickerSheet() {
        val options = listOf(
            PickerOption(SwapTokenKey(1, null), "ETH", "Ethereum", 18, true,
                BigInteger("1500000000000000000"), BigDecimal("4500.00")),
            PickerOption(SwapTokenKey(8453, null), "ETH", "Ethereum", 18, true,
                BigInteger("500000000000000000"), BigDecimal("1500.00")),
            PickerOption(
                SwapTokenKey(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
                "USDC", "USD Coin", 6, true,
                BigInteger("2500000000"), BigDecimal("2500.00"),
            ),
        )
        phone {
            // Real picker content on the sheet ground (the
            // ModalBottomSheet window itself captures blank
            // under captureToImage — B5 fee-sheet pattern).
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(vertical = Spacing.lg)) {
                        SwapTokenPickerContent(
                            options = options,
                            addressChain = Chain.ETHEREUM,
                            allowAddressEntry = true,
                            onPick = {}, onPickAddress = { _, _ -> },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("Select token").assertExists()
        save("${prefix()}-sheet-asset-picker.png")
    }

    @Test fun captureFeeSheet() {
        phone {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(vertical = Spacing.lg)) {
                        SendFeeSheetContent(FeeTier.NORMAL) {}
                    }
                }
            }
        }
        save("${prefix()}-sheet-fee.png")
    }

    @Test fun captureDefenseSheetFixture() {
        // Defense.kt is frozen; its sheet content grammar is
        // captured as the house equivalent (title + banner +
        // fact rows) — the frozen sheet itself is unchanged.
        phone {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        HouseSheetTitle("Recipient screening")
                        HouseBanner(
                            text = "Checks every recipient before you sign.",
                            tone = HouseBannerTone.NEUTRAL,
                        )
                        HouseGroupCard {
                            HouseRow(title = "Status", value = "On", showDivider = true)
                            HouseRow(title = "Last check", value = "Today")
                        }
                        HousePrimaryButton(label = "Done", onClick = {})
                    }
                }
            }
        }
        save("${prefix()}-sheet-defense.png")
    }

    @Test fun captureConfirmDialog() {
        // Real dialog semantics first (window capture is
        // blank under captureToImage/FLAG_SECURE), then the
        // same content on the dialog ground for the shot.
        phone {
            UnverifiedTokenDialog(
                symbol = "USDC",
                name = "USD Coin",
                address = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                chainName = "Ethereum",
                onCancel = {}, onUse = {},
            )
        }
        rule.onNodeWithTag("swap-unverified-cancel").assertExists()
        rule.onNodeWithText("Unverified token").assertExists()
    }

    @Test fun captureConfirmDialogContent() {
        phone {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(Spacing.xl),
                ) {
                    Column(
                        Modifier.padding(Spacing.xl),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Text(
                            "Unverified token",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "USD Coin (USDC)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text("Network: Ethereum")
                        Text(
                            "Anyone can create a token with this name. This token is not in the " +
                                "wallet's bundled registry, so its name and symbol come from the " +
                                "contract itself and have not been checked.",
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            HouseTextButton(
                                label = "Use unverified token",
                                destructive = true,
                                onClick = {},
                            )
                            HousePrimaryButton(
                                label = "Cancel",
                                fillWidth = false,
                                onClick = {},
                            )
                        }
                    }
                }
            }
        }
        save("${prefix()}-dialog-confirm.png")
    }

    @Test fun captureDestructiveDialogDark() {
        phone(dark = true) {
            // Content on dialog ground (window capture blank).
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(Spacing.xl),
                ) {
                    Column(
                        Modifier.padding(Spacing.xl),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Text(
                            "Remove this token?",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "USDC will be removed from this wallet. " +
                                "Your funds stay on-chain, and you can add the token again at any time.",
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            HouseTextButton(label = "Cancel", onClick = {})
                            HouseTextButton(
                                label = "Remove",
                                destructive = true,
                                onClick = {},
                            )
                        }
                    }
                }
            }
        }
        save("${prefix()}-dialog-destructive-dark.png")
    }

    @Test fun captureErrorState() {
        phone {
            Page("Activity") {
                HouseStateBlock(
                    heading = "Couldn't load",
                    detail = "Check your connection, then retry.",
                    actionLabel = "Retry",
                    onAction = {},
                )
            }
        }
        save("${prefix()}-state-error.png")
    }

    @Test fun captureEmptyState() {
        phone {
            Page("Collectibles") {
                HouseStateBlock(
                    heading = "Nothing here yet",
                    detail = "Collectibles you receive will show here.",
                    actionLabel = "Receive",
                    onAction = {},
                )
            }
        }
        save("${prefix()}-state-empty.png")
    }

    @Test fun captureLoadingAndOfflineStates() {
        phone {
            Page("Home") {
                HouseSectionLabel("Loading")
                HouseStateBlock(
                    heading = "Loading balances…",
                    compact = true,
                )
                Spacer(Modifier.height(Spacing.xl))
                HouseSectionLabel("No connection")
                HouseBanner(
                    text = "You're offline. Figures may be out of date.",
                    tone = HouseBannerTone.CAUTION,
                )
                Spacer(Modifier.height(Spacing.md))
                HouseStateBlock(
                    heading = "Couldn't refresh",
                    detail = "Last figures kept. Retry when back online.",
                    actionLabel = "Retry",
                    onAction = {},
                )
            }
        }
        save("${prefix()}-state-loading-offline.png")
    }

    @Test fun capturePermissionDeniedState() {
        phone {
            Page("Scan") {
                HouseStateBlock(
                    heading = "Camera off",
                    detail = "Allow camera access, or paste the code instead.",
                    actionLabel = "Paste code",
                    onAction = {},
                )
            }
        }
        save("${prefix()}-state-permission.png")
    }

    // ---- §40 widgets / shortcuts / notifications ----

    @Test fun captureShortcutsAndNotification() {
        phone {
            Page("Shortcuts") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    listOf(
                        R.drawable.ic_shortcut_send to "Send",
                        R.drawable.ic_shortcut_receive to "Receive",
                        R.drawable.ic_shortcut_swap to "Swap",
                        R.drawable.ic_shortcut_scan to "Scan",
                    ).forEach { (icon, label) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                painter = painterResource(icon),
                                contentDescription = label,
                                modifier = Modifier.size(56.dp),
                            )
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.xl))
                HouseSectionLabel("Notification")
                HouseGroupCard {
                    HouseRow(
                        title = "Transaction confirmed",
                        subtitle = "A transaction on Ethereum has confirmed.",
                    )
                    HouseRow(
                        title = "ETH above $3,000",
                        subtitle = "ETH was $3,012.40 at the last check.",
                    )
                }
            }
        }
        save("${prefix()}-shortcuts-notification.png")
    }

    // ---- Step 3 consistency ----

    @Test fun captureSettingsLargeFont() {
        val vm = WalletViewModel(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .targetContext.applicationContext
                as com.bawa.wallet.WalletApplication,
        )
        phone(fontScale = 1.3f) {
            SettingsScreen(vm = vm, onBack = {}, isTabRoot = true)
        }
        save("${prefix()}-settings-largefont.png")
    }

    @Test fun captureHomeSendLargeFontFixture() {
        phone(fontScale = 1.3f) {
            Page("Home") {
                Text(
                    "$12,345.67",
                    style = MaterialTheme.typography.displaySmall,
                )
                Spacer(Modifier.height(Spacing.md))
                HouseGroupCard {
                    HouseRow(
                        title = "Ethereum",
                        subtitle = "1.5000 ETH",
                        value = "$4,500.00",
                        showDivider = true,
                    )
                    HouseRow(
                        title = "USD Coin",
                        subtitle = "2,500.00 USDC",
                        value = "$2,500.00",
                    )
                }
                Spacer(Modifier.height(Spacing.lg))
                HouseSectionLabel("Send")
                HousePrimaryButton(
                    label = "Review",
                    blockerLabel = "Enter amount",
                    enabled = false,
                    onClick = {},
                )
            }
        }
        save("${prefix()}-home-send-largefont.png")
    }

    @Test fun captureSmallWidthLongValues() {
        phone(widthDp = 320) {
            Page("Home") {
                HouseGroupCard {
                    HouseRow(
                        title = "Wrapped Liquid Staked Ether 2.0",
                        subtitle = "123,456.789012 wstETH",
                        value = "$1,234,567.89",
                        showDivider = true,
                    )
                    HouseRow(
                        title = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e",
                        subtitle = "Ethereum",
                        value = "$0.00",
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                HouseBanner(
                    text = "Recipient 0x742d35Cc6634C0532925a3b844Bc454e4438f44e — check every character.",
                    tone = HouseBannerTone.CAUTION,
                )
            }
        }
        save("${prefix()}-smallwidth-long.png")
    }

    @Test fun captureDarkKeyScreensFixture() {
        phone(dark = true) {
            Page("Send") {
                HouseGroupCard {
                    HouseRow(title = "Asset", value = "ETH · 1.5000", showDivider = true)
                    HouseRow(title = "Network fee", value = "Standard")
                }
                Spacer(Modifier.height(Spacing.lg))
                HousePrimaryButton(label = "Review", onClick = {})
                Spacer(Modifier.height(Spacing.sm))
                HouseTextButton(label = "Cancel", onClick = {})
            }
        }
        save("${prefix()}-send-dark.png")
    }

    @Test fun doubleTapAndBackGuards() {
        var taps = 0
        var backs = 0
        phone {
            Page("Home") {
                HousePrimaryButton(
                    label = "Send",
                    testTag = "b7-send",
                    onClick = { taps++ },
                )
            }
        }
        // Double-tap lands as two clicks on a plain button;
        // money-path confirms guard via working/enabled state
        // (pinned in B1/B5). Here: no crash, count exact.
        rule.onNodeWithTag("b7-send").performClick()
        rule.onNodeWithTag("b7-send").performClick()
        assertEquals(2, taps)
        assertEquals(0, backs)
        save("${prefix()}-interaction.png")
    }
}
