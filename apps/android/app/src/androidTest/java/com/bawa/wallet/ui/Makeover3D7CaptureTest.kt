package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER III Step 4 D7: dark + large-font + small-screen
 * completeness captures on the REAL app. Existing test
 * wallet unlocked in place only: no mnemonic entered, no
 * wallet created/imported, nothing broadcast, no connected
 * test mnemonic. Config (font scale / density / rotation)
 * is set by the driver via adb before each run; dark is set
 * through the app's own Appearance picker and restored to
 * System at the end of the dark tour. Auto-lock is set to
 * the user's own 30-minute maximum (test fixture only, D2
 * precedent) so long tours are not locked mid-leg.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D7CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("d7prefix") ?: "after-d7"

    private fun shot(name: String) {
        Thread.sleep(900)
        save("${prefix()}-$name.png")
        log("OK ${prefix()}-$name")
    }

    private fun hasTagNow(tag: String): Boolean =
        runCatching {
            rule.onAllNodes(hasTestTag(tag))
                .fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)

    private fun backChevron() {
        val desc = listOf("Back", "Portfolio").firstOrNull {
            rule.onAllNodes(hasContentDescription(it))
                .fetchSemanticsNodes().isNotEmpty()
        }
        if (desc != null) {
            rule.onNodeWithContentDescription(desc).performClick()
        } else {
            backKey()
        }
        Thread.sleep(1_200)
    }

    private fun prepare() {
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
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_000)
        if (hasTextNow("Portfolio")) clickText("Portfolio")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
    }

    private fun passScamGate() {
        Thread.sleep(800)
        if (hasTextNow("I understand and agree")) {
            runCatching {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                Thread.sleep(500)
                clickTag("scam-gate-confirm")
            }
            Thread.sleep(1_000)
        }
        passGate()
    }

    private fun openHub() {
        recover()
        openSettingsHub()
        Thread.sleep(1_200)
    }

    private fun hubSection(name: String, tag: String, waitMs: Long = 2_500) {
        section(name) {
            // Dispatches on the tag's current IA home.
            recover()
            openRow(tag)
            Thread.sleep(waitMs)
            unlockIfNeeded()
            shot(name)
            backChevron()
        }
    }

    /** Dark tour: every section family. Appearance -> Dark
     *  first, System restored last. */
    @Test
    fun captureDarkTour() {
        prepare()
        section("dark-set") {
            openHub()
            clickTag("settings-hub-appearance")
            Thread.sleep(1_000)
            clickText("Dark")
            Thread.sleep(1_000)
            shot("dark-appearance")
            backChevron()
            clickText("Portfolio")
            Thread.sleep(1_500)
        }
        // Money family.
        section("dark-home") { shot("dark-home") }
        section("dark-send") {
            clickText("Send"); passScamGate(); shot("dark-send")
            if (hasTagNow("send-asset-selector")) {
                clickTag("send-asset-selector")
                Thread.sleep(1_500)
                shot("dark-sheet-asset-picker")
                backKey(); Thread.sleep(800)
            }
        }
        section("dark-batch") {
            clickText("Send"); passScamGate()
            if (hasTagNow("send-batch-open")) {
                clickTag("send-batch-open")
                Thread.sleep(1_500)
                shot("dark-batch-send")
                backChevron()
            } else log("SKIP dark-batch: no door")
        }
        section("dark-receive") {
            clickText("Receive"); Thread.sleep(1_500)
            shot("dark-receive")
        }
        section("dark-swap") {
            clickText("Swap"); passScamGate(); shot("dark-swap")
        }
        section("dark-token") {
            clickText("Portfolio"); Thread.sleep(1_000)
            clickTag("global-search-entry"); Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field")
                .performTextInput("Ethereum")
            Thread.sleep(3_000)
            val eth = rule.onAllNodesWithText("Ethereum")
            if (eth.fetchSemanticsNodes().size > 1) {
                eth[1].performClick()
                runCatching {
                    rule.waitUntil(20_000) {
                        rule.onAllNodesWithText("$", substring = true)
                            .fetchSemanticsNodes().isNotEmpty()
                    }
                }
                Thread.sleep(2_000)
                shot("dark-token")
                backChevron()
            } else log("SKIP dark-token: no result")
        }
        // Activity family.
        section("dark-collectibles") {
            clickText("Portfolio"); Thread.sleep(1_000)
            clickText("Collectibles"); Thread.sleep(6_000)
            shot("dark-collectibles")
            clickText("Assets"); Thread.sleep(1_000)
        }
        section("dark-activity") {
            openActivity(); Thread.sleep(6_000)
            shot("dark-activity")
            backChevron()
        }
        section("dark-positions") {
            clickTag("positions-open"); Thread.sleep(6_000)
            unlockIfNeeded()
            shot("dark-positions")
            backChevron()
        }
        hubSection("dark-approvals", "more-approvals", 8_000)
        section("dark-defense") {
            openHub()
            clickTag("settings-hub-security"); Thread.sleep(1_500)
            repeat(3) {
                if (!hasTextNow("Safety report")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(600)
                }
            }
            clickText("Safety report"); Thread.sleep(2_000)
            shot("dark-defense")
            backChevron()
        }
        // Connect family.
        section("dark-search") {
            recover(); Thread.sleep(1_000)
            clickTag("global-search-entry"); Thread.sleep(3_000)
            shot("dark-search")
            backChevron()
        }
        section("dark-add-token") {
            recover(); Thread.sleep(1_000)
            repeat(5) {
                if (!hasTextNow("Add token")) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(500)
                }
            }
            clickText("Add token"); Thread.sleep(2_000)
            shot("dark-add-token")
            backChevron()
        }
        section("dark-accounts") {
            recover(); Thread.sleep(1_000)
            clickTag("account-chip"); Thread.sleep(2_500)
            shot("dark-accounts")
            backChevron()
        }
        section("dark-scan") {
            recover(); Thread.sleep(1_000)
            clickTag("hero-scan"); Thread.sleep(2_500)
            shot("dark-scan")
            backChevron()
        }
        section("dark-dapps") {
            recover()
            openBrowser(); Thread.sleep(3_000)
            unlockIfNeeded()
            shot("dark-dapps")
            runCatching {
                rule.waitUntilExactlyOneExists(
                    hasTestTag("discover-row-uniswap"), 8_000,
                )
                clickTag("discover-row-uniswap")
                Thread.sleep(2_000)
                shot("dark-sheet-dapp")
                backKey(); Thread.sleep(800)
            }.onFailure { log("SKIP dark-sheet-dapp: $it") }
            backChevron()
        }
        section("dark-contacts") {
            recover()
            openMoreRow("more-contacts"); Thread.sleep(2_000)
            shot("dark-contacts")
            backChevron()
        }
        // Chains family: Non-EVM detail via home row.
        section("dark-nonevm") {
            recover(); Thread.sleep(1_500)
            runCatching { clickText("Small balances") }
            Thread.sleep(1_500)
            var found = false
            repeat(6) {
                if (!found && hasTextNow("Bitcoin")) found = true
                if (!found) {
                    rule.onRoot().performTouchInput { swipeUp() }
                    Thread.sleep(600)
                }
            }
            if (found) {
                val rows = rule.onAllNodesWithText("Bitcoin")
                rows[rows.fetchSemanticsNodes().size - 1].performClick()
                Thread.sleep(4_000)
                shot("dark-nonevm-detail")
                backChevron()
            } else log("SKIP dark-nonevm: row not found")
        }
        // Settings family.
        section("dark-settings") { openHub(); shot("dark-settings") }
        hubSection("dark-security", "settings-hub-security", 2_000)
        hubSection("dark-currency", "settings-hub-currency", 2_000)
        hubSection("dark-networks", "settings-hub-networks", 2_500)
        hubSection("dark-advanced", "settings-hub-advanced", 2_000)
        // Alerts/gas/paper hub rows exist only while their
        // Widget feature is on (by design); the fixture
        // class captures those three dark without leaving
        // any feature enabled.
        // Doorway family: lock -> Unlock + recovery, dark.
        section("dark-doorway") {
            openHub()
            runCatching {
                rule.onNodeWithText("Lock wallet now")
                    .performScrollTo()
            }
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(
                hasText("Welcome back"), 15_000,
            )
            Thread.sleep(1_000)
            shot("dark-unlock")
            if (hasTextNow("Forgot password?")) {
                clickText("Forgot password?")
                Thread.sleep(1_500)
                shot("dark-recovery")
                backChevron()
            }
            unlockIfNeeded()
        }
        // Restore System appearance.
        section("dark-restore") {
            openHub()
            clickTag("settings-hub-appearance")
            Thread.sleep(1_000)
            clickText("System")
            Thread.sleep(800)
            backChevron()
            clickText("Portfolio")
        }
        log("DONE d7-dark")
    }

    /** Money + settings + security at the driver's font
     *  scale (1.3 / 2.0) or density (320dp) or rotation
     *  (landscape). Prefix distinguishes the run. */
    @Test
    fun captureConfigTour() {
        val p = prefix()
        prepare()
        shot("home")
        section("send") {
            clickText("Send"); passScamGate(); shot("send")
            runCatching {
                rule.onNodeWithTag("send-fee-line").performScrollTo()
                Thread.sleep(700); shot("send-tail")
            }.onFailure { log("FAIL send-tail: $it") }
        }
        section("receive") {
            clickText("Receive"); Thread.sleep(1_500)
            if (!hasTextNow("Copy address")) {
                // Landscape nav tap can land during the
                // rotation settle; one retry, logged.
                log("NOTE receive-retry")
                clickText("Receive"); Thread.sleep(1_500)
            }
            log("NOTE receive-copy-visible=" + hasTextNow("Copy address"))
            shot("receive")
        }
        section("swap") {
            clickText("Swap"); passScamGate(); shot("swap")
            runCatching {
                rule.onNodeWithTag("swap-slippage-row").performScrollTo()
                Thread.sleep(700); shot("swap-tail")
            }.onFailure { log("FAIL swap-tail: $it") }
        }
        section("settings") {
            openHub(); shot("settings")
            runCatching {
                rule.onNodeWithTag("settings-hub-advanced")
                    .performScrollTo()
                Thread.sleep(700); shot("settings-tail")
            }.onFailure { log("FAIL settings-tail: $it") }
        }

        section("home-tail") {
            recover(); Thread.sleep(1_500)
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp() }
                Thread.sleep(500)
            }
            shot("home-tail")
        }
        log("DONE d7-config $p")
    }
}

/**
 * D7 dark fixtures for surfaces the real tour cannot reach
 * without destroying state: doorway Welcome/Import/Watch
 * (existing wallet must not be cleared, no mnemonic),
 * sheet/dialog contents (own window captures blank under
 * captureToImage — B7 pattern, content on sheet ground),
 * Widget-gated Alerts/Gas/Paper (features restored off),
 * Licences. Fixture data is public/example only.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D7FixtureCaptureTest {
    @get:Rule
    val rule = androidx.compose.ui.test.junit4.createComposeRule()

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("d7prefix") ?: "after-d7"

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val roots = rule.onAllNodes(
            androidx.compose.ui.test.isRoot(),
        )
        val bitmap = roots[0].captureToImage()
        java.io.File(dir, name).outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D7", "SAVED $name")
    }

    private fun phoneDark(
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            com.bawa.wallet.ui.theme.BawaWalletTheme(
                darkTheme = true,
            ) {
                androidx.compose.material3.Surface(
                    modifier = androidx.compose.ui.Modifier.size(
                        412.dp, 915.dp,
                    ),
                ) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    private fun vm(): WalletViewModel = WalletViewModel(
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.applicationContext
            as com.bawa.wallet.WalletApplication,
    )

    @Test fun captureDoorwayDark() {
        phoneDark {
            com.bawa.wallet.ui.screens.OnboardingScreen(
                vm = vm(),
                biometricAvailable = false,
                onRequestBiometricCipher = {},
            )
        }
        save("${prefix()}-dark-welcome.png")
    }

    @Test fun captureImportDark() {
        phoneDark {
            com.bawa.wallet.ui.screens.OnboardingScreen(
                vm = vm(),
                biometricAvailable = false,
                onRequestBiometricCipher = {},
            )
        }
        rule.onNodeWithText("Import recovery phrase").performClick()
        Thread.sleep(1_000)
        save("${prefix()}-dark-import.png")
    }

    @Test fun captureWatchDark() {
        phoneDark {
            com.bawa.wallet.ui.screens.OnboardingScreen(
                vm = vm(),
                biometricAvailable = false,
                onRequestBiometricCipher = {},
            )
        }
        rule.onNodeWithTag("welcome-watch").performClick()
        Thread.sleep(1_000)
        save("${prefix()}-dark-watch.png")
    }

    @Test fun captureSheetAssetPickerDark() {
        val options = listOf(
            com.bawa.wallet.swap.PickerOption(
                com.bawa.wallet.swap.SwapTokenKey(1, null),
                "ETH", "Ethereum", 18, true,
                java.math.BigInteger("1500000000000000000"),
                java.math.BigDecimal("4500.00"),
            ),
            com.bawa.wallet.swap.PickerOption(
                com.bawa.wallet.swap.SwapTokenKey(
                    1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                ),
                "USDC", "USD Coin", 6, true,
                java.math.BigInteger("2500000000"),
                java.math.BigDecimal("2500.00"),
            ),
        )
        phoneDark {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize(),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
            ) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.material3.MaterialTheme
                        .shapes.extraLarge,
                    color = androidx.compose.material3.MaterialTheme
                        .colorScheme.surfaceContainer,
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.padding(
                            vertical = com.bawa.wallet.ui.theme
                                .Spacing.lg,
                        ),
                    ) {
                        com.bawa.wallet.ui.screens
                            .SwapTokenPickerContent(
                                options = options,
                                addressChain = com.bawa.wallet
                                    .chains.Chain.ETHEREUM,
                                allowAddressEntry = true,
                                onPick = {},
                                onPickAddress = { _, _ -> },
                            )
                    }
                }
            }
        }
        save("${prefix()}-dark-sheet-asset-picker-fixture.png")
    }

    @Test fun captureSheetFeeDark() {
        phoneDark {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize(),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
            ) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.material3.MaterialTheme
                        .shapes.extraLarge,
                    color = androidx.compose.material3.MaterialTheme
                        .colorScheme.surfaceContainer,
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.padding(
                            vertical = com.bawa.wallet.ui.theme
                                .Spacing.lg,
                        ),
                    ) {
                        com.bawa.wallet.ui.screens.SendFeeSheetContent(
                            com.bawa.wallet.send.FeeTier.NORMAL,
                        ) {}
                    }
                }
            }
        }
        save("${prefix()}-dark-sheet-fee.png")
    }







    @Test fun captureNonevmDark() {
        // Public BIP-173 example address, display only —
        // nothing derived, nothing connected.
        val item = WalletViewModel.NonEvmUi(
            kind = "BTC", name = "Bitcoin", symbol = "BTC",
            address = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq",
            balanceRaw = java.math.BigInteger("250000"), decimals = 8,
            usdPrice = java.math.BigDecimal("97412.50"),
            usdValue = java.math.BigDecimal("243.53"),
        )
        phoneDark {
            com.bawa.wallet.ui.screens.NonEvmScreen(
                vm(), item, onBack = {},
            )
        }
        Thread.sleep(1_500)
        save("${prefix()}-dark-nonevm-detail.png")
    }

    @Test fun captureLicencesDark() {
        phoneDark {
            com.bawa.wallet.ui.screens.LicencesScreen(onBack = {})
        }
        save("${prefix()}-dark-licences.png")
    }

}
