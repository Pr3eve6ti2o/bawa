package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.HouseStateBlock
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.SkeletonAssetRows
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER IV STEP 3 consistency + real-use drive.
 * Modes (instrumentation arg "mode", prefix arg "prefix"):
 *  tour   — import public test mnemonic, every tab twice,
 *           double-taps, back nav, scan-denied, lock/unlock,
 *           light then dark. Run after pm clear.
 *  create — fresh create (concealed phrase only, defer),
 *           home/receive/send/swap/settings/lock/unlock.
 *  key    — already-imported wallet: Home/Send/Swap/
 *           Settings/Unlock captures (size/font runs).
 *  offline— already-imported: Home/Activity/Search/Swap
 *           with network blocked by the driver.
 * Public test mnemonic only; never real funds/keys.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step3CaptureTest : Makeover3CaptureBase() {

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private fun p(): String = arg("prefix", "step3")

    private fun tapCount(label: String) {
        val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
        log("STEP3 clickables $label=$n")
    }

    /** Double-tap a text target; log where we land. */
    private fun doubleTapText(text: String, label: String) {
        runCatching {
            val nodes = rule.onAllNodesWithText(text)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) {
                nodes[0].performClick()
                runCatching { nodes[0].performClick() }
                Thread.sleep(1_500)
                log("STEP3 double-tap $label OK portfolio=${hasTextNow("Portfolio")}")
            } else {
                log("STEP3 double-tap $label ABSENT")
            }
        }.onFailure { log("STEP3 double-tap $label FAIL $it") }
    }

    private fun tabsTour(suffix: String) {
        unlockIfNeeded()
        clickText("Portfolio")
        Thread.sleep(4_000)
        save("${p()}-tour-home$suffix.png")
        tapCount("home$suffix")
        // Every tab twice (second tap = same-tab reselect).
        listOf("Send", "Swap", "Receive", "Settings", "Portfolio").forEach { tab ->
            section("tab-$tab$suffix") {
                clickText(tab)
                Thread.sleep(1_500)
                passGate()
                save("${p()}-tour-${tab.lowercase()}$suffix.png")
                tapCount("$tab$suffix")
                doubleTapText(tab, "tab-$tab$suffix")
                save("${p()}-tour-${tab.lowercase()}-again$suffix.png")
            }
        }
        // Segment + search + activity entries, back each time.
        section("collectibles$suffix") {
            clickText("Portfolio")
            clickText("Collectibles")
            Thread.sleep(3_000)
            save("${p()}-tour-collectibles$suffix.png")
            clickText("Assets")
        }
        section("search$suffix") {
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            save("${p()}-tour-search$suffix.png")
            backKey()
            log("STEP3 back-from-search portfolio=${hasTextNow("Portfolio")}")
        }
        section("activity$suffix") {
            openActivity()
            save("${p()}-tour-activity$suffix.png")
            back()
            log("STEP3 back-from-activity portfolio=${hasTextNow("Portfolio")}")
        }
        section("scan-denied$suffix") {
            clickText("Portfolio")
            clickTag("hero-scan")
            Thread.sleep(2_500)
            save("${p()}-tour-scan$suffix.png")
            log("STEP3 scan camera=${hasTextNow("camera")} permission=${hasTextNow("permission")}")
            backKey()
        }
        section("settings-sub$suffix") {
            openSettingsHub()
            save("${p()}-tour-settings-hub$suffix.png")
            clickTag("settings-hub-security")
            Thread.sleep(1_500)
            save("${p()}-tour-security$suffix.png")
            back()
            log("STEP3 back-from-security settings=${hasTextNow("Settings")}")
            clickText("Portfolio")
        }
    }

    @Test
    fun step3Tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        save("${p()}-tour-welcome.png")
        // Import screen: Continue must read disabled at 0.
        section("import-disabled") {
            clickText("Import recovery phrase")
            Thread.sleep(1_500)
            save("${p()}-tour-import-empty.png")
            log("STEP3 import blocker=${hasTextNow("12 or 24 words")}")
            doubleTapText("12 or 24 words", "import-continue-disabled")
            log("STEP3 import still=${hasTextNow("Import wallet")}")
            back()
        }
        importWallet()
        log("STEP3 imported")
        tabsTour("")
        // Lock / unlock (biometric unavailable on emulator:
        // password path is the designed state).
        section("lock-unlock") {
            openSettingsHub()
            doubleTapText("Lock wallet now", "lock")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            save("${p()}-tour-unlock.png")
            log("STEP3 unlock fingerprint=${hasTextNow("fingerprint")}")
            unlockIfNeeded()
            save("${p()}-tour-after-unlock.png")
        }
        // Dark leg.
        section("dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark")
            back()
            tabsTour("-dark")
        }
        log("STEP3 DONE tour")
    }

    @Test
    fun step3CreateWalkthrough() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        save("${p()}-walk-welcome.png")
        log("STEP3 walk confusion: none at welcome (3 doors)")
        clickText("Create new wallet")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-intro")).fetchSemanticsNodes().isNotEmpty()
        }
        save("${p()}-walk-backup-intro.png")
        clickTag("backup-intro-defer")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        save("${p()}-walk-password.png")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[inputs.fetchSemanticsNodes().size - 2].performTextInput(password)
        inputs[inputs.fetchSemanticsNodes().size - 1].performTextInput(password)
        doubleTapText("Create wallet", "create-wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        save("${p()}-walk-ready.png")
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(4_000)
        save("${p()}-walk-home.png")
        section("walk-receive") {
            clickText("Receive")
            Thread.sleep(2_500)
            save("${p()}-walk-receive.png")
            clickText("Portfolio")
        }
        section("walk-send") {
            clickText("Send")
            passGate()
            Thread.sleep(1_500)
            save("${p()}-walk-send.png")
            clickText("Portfolio")
        }
        section("walk-swap") {
            clickText("Swap")
            passGate()
            Thread.sleep(1_500)
            save("${p()}-walk-swap.png")
            clickText("Portfolio")
        }
        section("walk-settings-lock") {
            openSettingsHub()
            save("${p()}-walk-settings.png")
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            save("${p()}-walk-unlock.png")
            unlockIfNeeded()
            save("${p()}-walk-home-again.png")
        }
        log("STEP3 DONE create-walkthrough")
    }

    @Test
    fun step3KeySections() {
        // Wallet already imported by a prior leg; unlock if needed.
        Thread.sleep(2_000)
        unlockIfNeeded()
        section("key-home") {
            clickText("Portfolio")
            Thread.sleep(3_000)
            save("${p()}-home.png")
        }
        section("key-send") {
            clickText("Send")
            passGate()
            Thread.sleep(1_500)
            save("${p()}-send.png")
            clickText("Portfolio")
        }
        section("key-swap") {
            clickText("Swap")
            passGate()
            Thread.sleep(1_500)
            save("${p()}-swap.png")
            clickText("Portfolio")
        }
        section("key-token") {
            clickText("Portfolio")
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field").performTextInput("Ethereum")
            Thread.sleep(3_000)
            val eth = rule.onAllNodesWithText("Ethereum")
            if (eth.fetchSemanticsNodes().size > 1) {
                eth[1].performClick()
                Thread.sleep(4_000)
                save("${p()}-token.png")
                back()
            } else {
                log("STEP3 token result absent")
                backKey()
            }
        }
        section("key-settings") {
            openSettingsHub()
            save("${p()}-settings.png")
            clickText("Portfolio")
        }
        section("key-unlock") {
            openSettingsHub()
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            save("${p()}-unlock.png")
            unlockIfNeeded()
        }
        log("STEP3 DONE key ${p()}")
    }

    @Test
    fun step3Offline() {
        Thread.sleep(2_000)
        unlockIfNeeded()
        section("offline-home") {
            clickText("Portfolio")
            Thread.sleep(6_000)
            save("${p()}-home.png")
            log("STEP3 offline home offline=${hasTextNow("offline")} cached=${hasTextNow("Cached")}")
        }
        section("offline-activity") {
            openActivity()
            save("${p()}-activity.png")
            back()
        }
        section("offline-search") {
            clickText("Portfolio")
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field").performTextInput("Ethereum")
            Thread.sleep(4_000)
            save("${p()}-search.png")
            log("STEP3 offline search offline=${hasTextNow("offline")}")
            backKey()
        }
        section("offline-swap") {
            clickText("Swap")
            passGate()
            Thread.sleep(2_000)
            runCatching { clickText("1") }
            Thread.sleep(5_000)
            save("${p()}-swap.png")
            clickText("Portfolio")
        }
        log("STEP3 DONE offline")
    }
}

/** Harness leg: long names/amounts/addresses, empty vs
 *  partial, skeleton, large-font and narrow-width kit
 *  geometry. Fixture values only, labelled harness. */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step3HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[0].captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.getExternalFilesDir(null)
            ?.apply { mkdirs() }
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Composable
    private fun Page(dark: Boolean, fontScale: Float = 1f, widthDp: Int? = null, content: @Composable () -> Unit) {
        BawaWalletTheme(darkTheme = dark) {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, fontScale),
            ) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val mod = if (widthDp != null) {
                        Modifier.width(widthDp.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    Column(
                        mod.fillMaxSize().padding(Spacing.lg)
                            .verticalScroll(rememberScrollState()),
                    ) { content() }
                }
            }
        }
    }

    @Composable
    private fun LongFixtures() {
        HouseTopBar(title = "A very long account name here", onBack = {})
        Spacer(Modifier.height(Spacing.md))
        HouseRow(
            title = "Savings for the extremely long named goal account",
            value = "$1,234,567.89",
            chevron = true,
            onClick = {},
        )
        HouseRow(
            title = "Wrapped Staked Ether Derivative Token",
            value = "0.00000001 ETH",
            chevron = true,
            onClick = {},
        )
        HouseRow(
            title = "A contact with a remarkably long display name",
            value = "0x1234…5678",
            chevron = true,
            onClick = {},
        )
        Spacer(Modifier.height(Spacing.md))
        HouseInfoRow("Amount", "1,234,567.890123 ETH", valueMono = true, valueStrong = true)
        HouseInfoRow("Tiny", "0.000000000001 ETH", valueMono = true)
        HouseInfoRow("To", "0x12345678…12345678", valueMono = true)
        HouseInfoRow("Health factor", "1.83")
        Spacer(Modifier.height(Spacing.md))
        var taps by remember { mutableIntStateOf(0) }
        HousePrimaryButton(label = "Send 1,234,567.89 ETH", testTag = "harness-cta") { taps++ }
        Spacer(Modifier.height(Spacing.sm))
        HouseSecondaryButton(label = "Cancel", modifier = Modifier.fillMaxWidth()) {}
        Text("taps=$taps", style = MaterialTheme.typography.bodySmall)
    }

    @Test
    fun harnessLongAndStates() {
        rule.setContent { Page(dark = false) { LongFixtures() } }
        rule.waitForIdle()
        save("step3-harness-long.png")
        // Double-tap the primary CTA class in harness.
        rule.onNodeWithTag("harness-cta").performClick()
        rule.onNodeWithTag("harness-cta").performClick()
        rule.waitForIdle()
        save("step3-harness-long-doubletap.png")

    }

    @Test
    fun harnessStates() {
        rule.setContent {
            Page(dark = false) {
                HouseStateBlock(
                    heading = "No activity yet",
                    detail = "Transactions will appear here.",
                    actionLabel = "Receive",
                    onAction = {},
                )
                Spacer(Modifier.height(Spacing.md))
                HouseStateBlock(
                    heading = "Couldn't load everything",
                    detail = "Some networks didn't answer. What loaded is shown.",
                    actionLabel = "Try again",
                    onAction = {},
                )
                Spacer(Modifier.height(Spacing.md))
                HouseStateBlock(
                    heading = "You're offline",
                    detail = "Balances may be out of date.",
                    actionLabel = "Try again",
                    onAction = {},
                )
                Spacer(Modifier.height(Spacing.md))
                Text("Loading", style = MaterialTheme.typography.titleMedium)
                SkeletonAssetRows()
            }
        }
        rule.waitForIdle()
        save("step3-harness-states.png")

    }

    @Test
    fun harnessDark() {
        rule.setContent { Page(dark = true) { LongFixtures() } }
        rule.waitForIdle()
        save("step3-harness-long-dark.png")

    }

    @Test
    fun harnessFont13() {
        rule.setContent { Page(dark = false, fontScale = 1.3f) { LongFixtures() } }
        rule.waitForIdle()
        save("step3-harness-font13.png")

    }

    @Test
    fun harnessFont20() {
        rule.setContent { Page(dark = false, fontScale = 2.0f) { LongFixtures() } }
        rule.waitForIdle()
        save("step3-harness-font20.png")

    }

    @Test
    fun harnessNarrow() {
        rule.setContent { Page(dark = false, widthDp = 320) { LongFixtures() } }
        rule.waitForIdle()
        save("step3-harness-narrow.png")
    }
}
