package com.bawa.wallet.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bawa.wallet.R
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.NavTabIcon
import com.bawa.wallet.ui.screens.EmptyScene
import com.bawa.wallet.ui.screens.EmptyStateArt
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HouseChipRow
import com.bawa.wallet.ui.screens.HouseDialog
import com.bawa.wallet.ui.screens.HouseFilterButton
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseIconButton
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HousePickerField
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSearchField
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.HouseSheetTitle
import com.bawa.wallet.ui.screens.HouseSnackbarHost
import com.bawa.wallet.ui.screens.HouseStateBlock
import com.bawa.wallet.ui.screens.HouseStatusChip
import com.bawa.wallet.ui.screens.HouseStatusPill
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.ChipTone
import com.bawa.wallet.ui.screens.SkeletonApprovalCards
import com.bawa.wallet.ui.screens.SkeletonAssetRows
import com.bawa.wallet.ui.screens.SkeletonHistoryRows
import com.bawa.wallet.ui.screens.SkeletonPositionCards
import com.bawa.wallet.ui.screens.SkeletonQuoteBlock
import com.bawa.wallet.ui.screens.SkeletonTileGrid
import com.bawa.wallet.ui.screens.WalletKeypad
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER IV B7 whole-app captures (test code only).
 * Harness = real kit/sheet/dialog/state/widget-layout
 * composables with fixture values, labelled as harness;
 * no real keys/funds. Prefix/suffix args: before-b7 /
 * after-b7-loop1 / after-b7, "" or "-dark".
 * captureToImage (FLAG_SECURE); sheet/dialog/menu windows
 * are second roots — saveRootCapture takes the top root.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B7HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    @Composable
    private fun Page(title: String, content: @Composable () -> Unit) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            HouseTopBar(title = title, onBack = {})
            Spacer(Modifier.height(Spacing.md))
            content()
            Spacer(Modifier.height(Spacing.xl))
        }
    }

    @Composable
    private fun WidgetLayout(
        layout: Int,
        heightDp: Int,
        fill: (android.view.View) -> Unit,
    ) {
        val context = LocalContext.current
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    android.view.LayoutInflater.from(ctx)
                        .inflate(layout, null).also(fill)
                },
                modifier = Modifier.width(340.dp).height(heightDp.dp),
            )
        }
        // Keep the context read honest for lint.
        check(context.packageName.isNotEmpty())
    }

    @Test
    fun captureHarnessStates() {
        val prefix = arg("prefix", "after-b7")
        val suffix = arg("suffix", "").let { if (it == "light") "" else it }
        var state by mutableStateOf("sheet-picker")
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (state) {
                        "blank" -> Page("Kit") { Text("…") }
                        "sheet-picker" -> {
                            Page("Send") { Text("Ethereum", style = MaterialTheme.typography.titleMedium) }
                            HouseSheet(onDismissRequest = {}) {
                                Column(Modifier.padding(horizontal = Spacing.lg)) {
                                    HouseSheetTitle("Select token")
                                    Spacer(Modifier.height(Spacing.md))
                                    HouseSearchField("", {}, "Search tokens")
                                    Spacer(Modifier.height(Spacing.md))
                                    HouseGroupCard {
                                        HouseRow("Ethereum", value = "0.50", valueMono = true, chevron = true, showDivider = true, onClick = {})
                                        HouseRow("USD Coin", value = "250.00", valueMono = true, chevron = true, onClick = {})
                                        HouseRow("Solana", value = "2.10", valueMono = true, chevron = true, onClick = {})
                                    }
                                    Spacer(Modifier.height(Spacing.xl))
                                }
                            }
                        }
                        "sheet-fee" -> {
                            Page("Send") { Text("0.10 ETH", style = MaterialTheme.typography.titleMedium) }
                            HouseSheet(onDismissRequest = {}) {
                                Column(Modifier.padding(horizontal = Spacing.lg)) {
                                    HouseSheetTitle("Network fee")
                                    Spacer(Modifier.height(Spacing.md))
                                    HouseGroupCard {
                                        HouseRow("Standard", value = "0.00042 ETH", valueMono = true, showDivider = true)
                                        HouseRow("Fast", value = "0.00061 ETH", valueMono = true, showDivider = true)
                                        HouseRow("Slow", value = "0.00031 ETH", valueMono = true)
                                    }
                                    Spacer(Modifier.height(Spacing.lg))
                                    HousePrimaryButton("Use Standard", onClick = {})
                                    Spacer(Modifier.height(Spacing.xl))
                                }
                            }
                        }
                        "dialog-confirm" -> {
                            Page("Settings") { Text("Fingerprint unlock", style = MaterialTheme.typography.titleMedium) }
                            HouseDialog(
                                onDismissRequest = {},
                                title = "Update fingerprint unlock?",
                                text = {
                                    Text(
                                        "This wallet's fingerprint unlock uses an older " +
                                            "format. Update it now with one fingerprint check.",
                                    )
                                },
                                confirmButton = {
                                    // Mirrors the shipped caller species
                                    // each round (text before B7,
                                    // filled after).
                                    HousePrimaryButton(label = "Update", fillWidth = false, onClick = {})
                                },
                                dismissButton = {
                                    HouseTextButton(label = "Later", onClick = {})
                                },
                            )
                        }
                        "dialog-destructive" -> {
                            Page("Swap") { Text("Select token", style = MaterialTheme.typography.titleMedium) }
                            HouseDialog(
                                onDismissRequest = {},
                                title = "Unverified token",
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                        Text("Example (EXM)", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Anyone can create a token with this name. This token is not in the " +
                                                "wallet's bundled registry, so its name and symbol come from the " +
                                                "contract itself and have not been checked.",
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                },
                                confirmButton = {
                                    HouseTextButton(
                                        label = "Use unverified token",
                                        destructive = true,
                                        onClick = {},
                                    )
                                },
                                dismissButton = {
                                    // Shipped safety species: the
                                    // SAFE action is the filled
                                    // primary; the dangerous verb
                                    // stays destructive text.
                                    HousePrimaryButton(
                                        label = "Cancel",
                                        fillWidth = false,
                                        onClick = {},
                                    )
                                },
                            )
                        }
                        "dialog-remove" -> {
                            Page("Portfolio") { Text("Example", style = MaterialTheme.typography.titleMedium) }
                            HouseDialog(
                                onDismissRequest = {},
                                title = "Remove this token?",
                                text = {
                                    Text(
                                        "EXM will be removed from this wallet. " +
                                            "Your funds stay on-chain, and you can add the token again at any time.",
                                    )
                                },
                                confirmButton = {
                                    HousePrimaryButton(
                                        label = "Remove",
                                        destructive = true,
                                        fillWidth = false,
                                        onClick = {},
                                    )
                                },
                                dismissButton = {
                                    HouseTextButton(label = "Cancel", onClick = {})
                                },
                            )
                        }
                        "snackbar" -> {
                            val host = remember { SnackbarHostState() }
                            LaunchedEffect(Unit) {
                                host.showSnackbar(
                                    message = "Token hidden",
                                    actionLabel = "Undo",
                                    duration = SnackbarDuration.Indefinite,
                                )
                            }
                            Box(Modifier.fillMaxSize()) {
                                Page("Portfolio") {
                                    HouseGroupCard {
                                        HouseRow("Ethereum", value = "$1,500.00", valueMono = true, chevron = true, onClick = {})
                                    }
                                }
                                HouseSnackbarHost(
                                    host,
                                    Modifier.align(Alignment.BottomCenter)
                                        .padding(Spacing.lg),
                                )
                            }
                        }
                        "copy-toast" -> Box(Modifier.fillMaxSize()) {
                            Page("Receive") {
                                HouseGroupCard {
                                    HouseRow("Ethereum", value = "0xF278…1cdb", valueMono = true)
                                }
                            }
                            CopyToast(
                                "Address copied",
                                Modifier.align(Alignment.BottomCenter)
                                    .padding(bottom = Spacing.xxl),
                            )
                        }
                        "state-empty" -> Page("Activity") {
                            HouseStateBlock(
                                heading = "No transactions yet",
                                detail = "Received and sent transfers will appear here.",
                                actionLabel = "Receive",
                                onAction = {},
                                art = { EmptyStateArt(EmptyScene.ACTIVITY) },
                            )
                        }
                        "state-error" -> Page("Collectibles") {
                            HouseStateBlock(
                                heading = "Couldn't load collectibles",
                                detail = "Check your connection and try again.",
                                actionLabel = "Try again",
                                onAction = {},
                            )
                        }
                        "state-offline" -> Page("Search") {
                            HouseStateBlock(
                                heading = "You're offline",
                                detail = "Market search needs a connection. Your tokens still work.",
                                actionLabel = "Try again",
                                onAction = {},
                                art = { EmptyStateArt(EmptyScene.OFFLINE) },
                            )
                        }
                        "state-compact" -> Page("Token") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                HouseStateBlock(
                                    heading = "Price didn't load",
                                    compact = true,
                                    actionLabel = "Retry",
                                    onAction = {},
                                )
                                HouseStateBlock(
                                    heading = "No chart data",
                                    compact = true,
                                )
                            }
                        }
                        "skeleton-rows" -> Page("Portfolio") {
                            SkeletonAssetRows()
                            Spacer(Modifier.height(Spacing.lg))
                            SkeletonHistoryRows(count = 3)
                        }
                        "skeleton-cards" -> Page("Approvals") {
                            SkeletonApprovalCards(count = 1)
                            Spacer(Modifier.height(Spacing.lg))
                            SkeletonPositionCards(count = 1)
                            Spacer(Modifier.height(Spacing.lg))
                            SkeletonQuoteBlock()
                            Spacer(Modifier.height(Spacing.lg))
                            SkeletonTileGrid(count = 2)
                        }
                        "banners" -> Page("Send") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                HouseBanner("Network fee is unusually high right now.", tone = HouseBannerTone.CAUTION)
                                HouseBanner("This address has never been used. Check every character.", tone = HouseBannerTone.DANGER)
                                HouseBanner("Fees are estimated from the latest block.", tone = HouseBannerTone.NEUTRAL)
                            }
                        }
                        "menu" -> Page("Send") {
                            HousePickerField(
                                label = "Network",
                                value = "Ethereum",
                                options = listOf("Ethereum", "Base", "Arbitrum", "Polygon"),
                                onSelect = {},
                            )
                        }
                        "kit-buttons" -> Page("Kit") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                HousePrimaryButton("Send", onClick = {})
                                HousePrimaryButton("Send", blockerLabel = "Enter recipient", enabled = false, onClick = {})
                                HousePrimaryButton(label = "Remove", destructive = true, onClick = {})
                                HouseSecondaryButton("Cancel", modifier = Modifier.fillMaxWidth(), onClick = {})
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HouseTextButton(label = "View details", onClick = {})
                                    Spacer(Modifier.width(Spacing.md))
                                    HouseIconButton(AppIcons.SearchOutline, "Search", onClick = {})
                                    HouseIconButton(AppIcons.SettingsOutline, "Settings", onClick = {})
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    HouseQuickAction(AppIcons.SendOutline, "Send", onClick = {}, enabled = true)
                                    HouseQuickAction(AppIcons.ReceiveOutline, "Receive", onClick = {}, enabled = true)
                                    HouseQuickAction(AppIcons.SwapOutline, "Swap", onClick = {}, enabled = true)
                                    HouseQuickAction(AppIcons.QrCode, "Scan", onClick = {}, enabled = false)
                                }
                            }
                        }
                        "kit-rows-fields" -> Page("Kit") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                HouseGroupCard {
                                    HouseRow("Security", chevron = true, showDivider = true, onClick = {})
                                    HouseRow("Appearance", value = "System", chevron = true, showDivider = true, onClick = {})
                                    HouseRow("Currency", value = "USD", chevron = true, onClick = {})
                                }
                                HouseSelectorRow("Network", "Ethereum", onClick = {})
                                HouseSearchField("", {}, "Search tokens")
                                HouseField("", {}, "Recipient address", modifier = Modifier.fillMaxWidth())
                                HouseField("0x123", {}, "Recipient address", modifier = Modifier.fillMaxWidth(), error = "That address isn't valid.")
                                HouseGroupCard {
                                    HouseInfoRow("Network fee", "0.00042 ETH", valueMono = true)
                                    Spacer(Modifier.height(Spacing.sm))
                                    HouseInfoRow("You receive", "0.09958 ETH", valueStrong = true, valueMono = true)
                                }
                            }
                        }
                        "kit-chips-segmented" -> Page("Kit") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                                HouseSectionLabel("Chips")
                                HouseChipRow {
                                    HouseSelectChip("All", selected = true, onClick = {})
                                    HouseSelectChip("Ethereum", selected = false, onClick = {})
                                    HouseSelectChip("Base", selected = false, onClick = {})
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    HouseStatusPill("Confirmed", ChipTone.OK)
                                    HouseStatusPill("Pending", ChipTone.WARNING)
                                    HouseStatusPill("Failed", ChipTone.FAILED)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    HouseFilterButton(activeCount = 2, onClick = {})
                                    HouseStatusChip("Approvals incomplete", AppIcons.AlertOutline, alert = true, onClick = {})
                                }
                                HouseSectionLabel("Segmented")
                                SlidingSegmentedControl(
                                    items = listOf("Assets", "Collectibles"),
                                    selected = "Assets",
                                    onSelect = {},
                                    equalWeight = true,
                                ) { label, active ->
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(
                                            horizontal = Spacing.md,
                                            vertical = Spacing.lg,
                                        ),
                                    )
                                }
                            }
                        }
                        "kit-keypad-nav" -> Column(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.weight(1f).padding(horizontal = Spacing.lg),
                            ) {
                                HouseTopBar(title = "Send", onBack = {})
                                Spacer(Modifier.height(Spacing.xl))
                                Text(
                                    "0.10 ETH",
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(Spacing.lg))
                                WalletKeypad(onDigit = {}, onDot = {}, onBackspace = {})
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = Spacing.sm,
                            ) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                ) {
                                    val tabs = listOf(
                                        "Portfolio" to AppIcons.WalletOutline,
                                        "Send" to AppIcons.SendOutline,
                                        "Swap" to AppIcons.SwapOutline,
                                        "Receive" to AppIcons.ReceiveOutline,
                                        "Settings" to AppIcons.SettingsOutline,
                                    )
                                    tabs.forEach { (label, outline) ->
                                        NavigationBarItem(
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            selected = label == "Send",
                                            onClick = {},
                                            icon = {
                                                NavTabIcon(outline, label)
                                            },
                                            label = {
                                                Text(
                                                    label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        "kit-icons" -> Page("Icons") {
                            val icons = listOf(
                                AppIcons.WalletOutline, AppIcons.SendOutline,
                                AppIcons.ReceiveOutline, AppIcons.SwapOutline,
                                AppIcons.SettingsOutline, AppIcons.SearchOutline,
                                AppIcons.QrCode, AppIcons.CopyOutline,
                                AppIcons.ShareOutline, AppIcons.AlertOutline,
                                AppIcons.CheckOutline, AppIcons.CloseOutline,
                                AppIcons.ChevronRightOutline, AppIcons.ChevronDownOutline,
                                AppIcons.RefreshOutline, AppIcons.Eye,
                                AppIcons.EyeOffOutline, AppIcons.BellOutline,
                                AppIcons.ShieldCheck, AppIcons.Key,
                                AppIcons.Users, AppIcons.GlobeOutline,
                                AppIcons.FilterOutline, AppIcons.ExploreOutline,
                                AppIcons.Collectibles, AppIcons.ChartBar,
                                AppIcons.Clock, AppIcons.Bolt,
                                AppIcons.LinkOutline, AppIcons.PaletteOutline,
                            )
                            icons.chunked(5).forEach { rowIcons ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .padding(vertical = Spacing.md),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    rowIcons.forEach { icon ->
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }
                        }
                        "shortcuts" -> Page("Shortcuts") {
                            HouseGroupCard {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .padding(vertical = Spacing.md),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    listOf(
                                        R.drawable.ic_shortcut_send to "Send",
                                        R.drawable.ic_shortcut_receive to "Receive",
                                        R.drawable.ic_shortcut_swap to "Swap",
                                        R.drawable.ic_shortcut_scan to "Scan",
                                    ).forEach { (res, label) ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            AndroidView(
                                                factory = { ctx ->
                                                    android.widget.ImageView(ctx).apply {
                                                        setImageResource(res)
                                                    }
                                                },
                                                modifier = Modifier.size(56.dp),
                                            )
                                            Spacer(Modifier.height(Spacing.sm))
                                            Text(
                                                label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
        fun deviceShot(name: String) {
            // Second-root surfaces (sheet/dialog/menu windows)
            // composite only in a device screenshot; the
            // harness activity carries no FLAG_SECURE.
            val dir = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
                .getExternalFilesDir(null)
            val bitmap = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().uiAutomation.takeScreenshot()
            java.io.FileOutputStream(
                java.io.File(dir, "$prefix-$name$suffix.png"),
            ).use { out ->
                bitmap.compress(
                    android.graphics.Bitmap.CompressFormat.PNG, 100, out,
                )
            }
        }
        fun shot(name: String, waitMs: Long = 1_200) {
            if (name.startsWith("sheet-") || name.startsWith("dialog-")) {
                // Reset overlay composition between consecutive
                // sheet/dialog states (second same-species
                // overlay otherwise never enters).
                state = "blank"
                Thread.sleep(1_000)
                rule.waitForIdle()
            }
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            if (name.startsWith("sheet-") || name.startsWith("dialog-")) {
                // Dialog windows fade in on their own clock;
                // settle before the device screenshot.
                if (name.startsWith("dialog-")) Thread.sleep(2_500)
                deviceShot(name)
            } else {
                saveRootCapture(rule, "$prefix-$name$suffix.png")
            }
        }
        shot("sheet-picker", 1_800)
        shot("sheet-fee")
        shot("dialog-confirm", 4_000)
        shot("dialog-destructive", 4_000)
        shot("dialog-remove", 4_000)
        shot("snackbar", 1_800)
        shot("copy-toast")
        shot("state-empty")
        shot("state-error")
        shot("state-offline")
        shot("state-compact")
        shot("skeleton-rows")
        shot("skeleton-cards")
        shot("banners")
        // Menu: open the picker, capture the second root.
        state = "menu"
        Thread.sleep(1_000)
        rule.waitForIdle()
        runCatching {
            rule.onNodeWithText("Network", substring = true)
                .performClick()
        }
        Thread.sleep(1_000)
        rule.waitForIdle()
        deviceShot("menu")
        shot("kit-buttons")
        shot("kit-rows-fields")
        shot("kit-chips-segmented")
        shot("kit-keypad-nav")
        shot("kit-icons")
        shot("widget-portfolio-masked")
        shot("widget-portfolio-figures")
        shot("widget-watchlist")
        shot("widget-watchlist-empty")
        shot("shortcuts")
    }
}

/**
 * B7 consistency tour: import the public test mnemonic,
 * walk every tab and the main section entries once, open
 * one real sheet and one real menu. Honest states only;
 * no phrase revealed, no funds moved.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B7CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "after-b7"

    private fun unlockB7() {
        if (hasTextNow("Welcome back")) {
            rule.onNode(hasSetTextAction()).performTextInput(password)
            clickText("Unlock")
            rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
            Thread.sleep(1_500)
        }
    }

    private fun ownSection(name: String, block: () -> Unit) {
        val result = runCatching(block)
        if (result.isSuccess) {
            log("OK $name")
        } else {
            log("FAIL $name: ${result.exceptionOrNull()}")
            runCatching { save("b7-fail-$name.png") }
        }
        runCatching {
            unlockB7()
            var guard = 0
            while (!hasTextNow("Portfolio") && guard < 5) {
                backKey()
                unlockB7()
                guard++
            }
            if (hasTextNow("Portfolio")) tapBottomNav(rule, "Portfolio")
        }
    }

    @Test
    fun captureConsistencyTour() {
        val p = prefix()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
        clickText("Import recovery phrase")
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        clickTag("ready-skip")
        rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
        Thread.sleep(4_000)

        ownSection("tour-home") {
            save("$p-tour-home.png")
        }
        ownSection("tour-collectibles") {
            clickText("Collectibles")
            Thread.sleep(2_000)
            save("$p-tour-collectibles.png")
        }
        ownSection("tour-search") {
            tapBottomNav(rule, "Portfolio")
            // Home search affordance (icon, labelled).
            val search = rule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription("Search"),
            )
            if (search.fetchSemanticsNodes().isNotEmpty()) {
                search[0].performClick()
            } else {
                clickText("Search")
            }
            Thread.sleep(2_000)
            save("$p-tour-search.png")
            backKey()
            Thread.sleep(1_000)
        }
        ownSection("tour-activity") {
            tapBottomNav(rule, "Portfolio")
            runCatching {
                rule.onNodeWithText("Activity")
                    .performScrollTo()
            }
            Thread.sleep(800)
            clickText("Activity")
            Thread.sleep(3_000)
            save("$p-tour-activity.png")
            // Real sheet: activity filters, when present.
            if (hasTextNow("Filters")) {
                clickText("Filters")
                Thread.sleep(1_500)
                save("$p-tour-activity-sheet.png")
                backKey()
                Thread.sleep(1_000)
            }
            backKey()
            Thread.sleep(1_000)
        }
        ownSection("tour-send") {
            tapBottomNav(rule, "Send")
            Thread.sleep(1_500)
            save("$p-tour-send.png")
        }
        ownSection("tour-swap") {
            tapBottomNav(rule, "Swap")
            Thread.sleep(1_500)
            save("$p-tour-swap.png")
        }
        ownSection("tour-receive") {
            tapBottomNav(rule, "Receive")
            Thread.sleep(1_500)
            save("$p-tour-receive.png")
            // Real menu: receive network selector.
            runCatching {
                rule.onNodeWithTag("receive-asset-selector")
                    .performClick()
            }
            Thread.sleep(1_500)
            save("$p-tour-receive-menu.png")
            backKey()
            Thread.sleep(1_000)
        }
        ownSection("tour-settings") {
            openSettingsHub()
            Thread.sleep(1_500)
            save("$p-tour-settings.png")
            clickTag("settings-hub-security")
            Thread.sleep(1_500)
            save("$p-tour-security.png")
            backKey()
            Thread.sleep(1_000)
        }
        ownSection("tour-accounts") {
            // Accounts live in More only (current IA).
            openMoreRow("more-accounts")
            Thread.sleep(1_000)
            if (rule.onAllNodes(hasTestTag("account-add"))
                    .fetchSemanticsNodes().isNotEmpty()
            ) {
                Thread.sleep(1_500)
                save("$p-tour-accounts.png")
                backKey()
                Thread.sleep(1_000)
            } else {
                log("NOTE account-add tag absent")
                save("$p-tour-accounts.png")
            }
        }
        log("DONE ${prefix()}")
    }
}
