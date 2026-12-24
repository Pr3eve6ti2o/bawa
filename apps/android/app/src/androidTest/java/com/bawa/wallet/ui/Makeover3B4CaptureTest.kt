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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.AddTokenPreviewContent
import com.bawa.wallet.ui.screens.ContactEditorContent
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.ContactsContent
import com.bawa.wallet.ui.screens.DiscoverContent
import com.bawa.wallet.ui.screens.GlobalSearchContent
import com.bawa.wallet.ui.screens.ScanScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/**
 * MAKEOVER III B4 connect/people captures (test code only).
 * Real-app tour: Search idle+typed, Add token, Accounts,
 * Scan permission/manual, DApps + detail sheet,
 * setup, Contacts settings home + overlay — light, then dark
 * Search + DApps. Prefix from instrumentation arg "b4prefix"
 * (after-b4-loop1 / after-b4). Run after pm clear (camera
 * permission revoked); public test mnemonic only.
 * FLAG_SECURE-safe via captureToImage.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B4CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b4prefix") ?: "after-b4"

    private fun backChevron(vararg descs: String) {
        val desc = descs.firstOrNull {
            rule.onAllNodes(
                androidx.compose.ui.test.hasContentDescription(it),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        if (desc != null) {
            rule.onNodeWithContentDescription(desc).performClick()
            Thread.sleep(1_500)
        } else {
            backKey()
        }
    }

    @Test
    fun captureConnectPeople() {
        val p = prefix()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)

        // §28 Search idle + typed.
        section("search") {
            clickTag("global-search-entry")
            Thread.sleep(6_000)
            save("$p-search.png"); log("OK $p-search")
            rule.onNodeWithTag("global-search-field").performTextInput("eth")
            Thread.sleep(4_000)
            save("$p-search-results.png"); log("OK $p-search-results")
            backChevron("Back")
        }

        // §29 Add token form.
        section("add-token") {
            clickTag("home-add-token")
            Thread.sleep(2_000)
            save("$p-add-token.png"); log("OK $p-add-token")
            backChevron("Portfolio", "Back")
        }

        // §26 Accounts.
        section("accounts") {
            clickTag("account-chip")
            Thread.sleep(3_000)
            save("$p-accounts.png"); log("OK $p-accounts")
            backChevron("Portfolio", "Back")
        }

        // §12 Scan permission + manual fallback (permission
        // revoked before the tour).
        section("scan") {
            clickTag("hero-scan")
            Thread.sleep(2_500)
            save("$p-scan.png"); log("OK $p-scan")
            backChevron("Back")
        }

        // §21 DApps + detail sheet, via the Browser tab.
        section("dapps") {
            openBrowser()
            Thread.sleep(3_000)
            unlockIfNeeded()
            save("$p-dapps.png"); log("OK $p-dapps")
            runCatching {
                unlockIfNeeded()
                if (!hasTextNow("DApps")) {
                    openBrowser(); Thread.sleep(2_000)
                }
                rule.waitUntilExactlyOneExists(
                    androidx.compose.ui.test.hasTestTag("discover-row-uniswap"), 10_000,
                )
                clickTag("discover-row-uniswap")
                Thread.sleep(2_000)
                if (hasTextNow("Welcome back")) {
                    unlockIfNeeded()
                    clickTag("discover-row-uniswap")
                    Thread.sleep(2_000)
                }
                save("$p-dapp-sheet.png"); log("OK $p-dapp-sheet")
                backKey()
                Thread.sleep(1_000)
            }.onFailure { log("FAIL dapp-sheet: $it") }
        }

        // §27 Contacts list via More (current IA; the
        // Settings contacts sub-screen has no hub row).
        section("contacts") {
            recover()
            openMoreRow("more-contacts")
            Thread.sleep(2_000)
            save("$p-contacts.png"); log("OK $p-contacts")
            backChevron("Back")
            backChevron("Back")
        }

        // Dark cheap: Search + DApps.
        runCatching {
            recover()
            Thread.sleep(3_000)
            unlockIfNeeded()
            Thread.sleep(1_000)
            clickText("Settings")
            Thread.sleep(1_000)
            clickTag("settings-hub-appearance")
            clickText("Dark")
            backChevron("Back")
            clickText("Portfolio")
            Thread.sleep(2_000)
            unlockIfNeeded()
            clickTag("global-search-entry")
            Thread.sleep(4_000)
            if (hasTextNow("Welcome back")) {
                unlockIfNeeded()
                clickTag("global-search-entry")
                Thread.sleep(3_000)
            }
            save("$p-search-dark.png"); log("OK $p-search-dark")
            backChevron("Back")
            openBrowser()
            Thread.sleep(3_000)
            unlockIfNeeded()
            save("$p-dapps-dark.png"); log("OK $p-dapps-dark")
        }.onFailure { log("FAIL dark: $it") }
        log("DONE b4")
    }
}

/**
 * B4 harness captures at phone size for states live data may
 * not reach: WC READY + proposal + tx/sign review (§22/§23,
 * fabricated fixtures — no real dapp signing), populated
 * Accounts + watch (§26), Contacts list/page/editor (§27),
 * Add-token preview (§29), Scan viewfinder (§12, camera
 * permission granted via adb before the harness run). Fixture data is public/example
 * only.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B4HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b4prefix") ?: "after-b4"

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        val bitmap = rule.onAllNodes(
            isRoot(),
        )[0].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3B4", "SAVED $name ${file.length()}B")
    }

    private fun phone(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    private val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun captureAccountsPopulated() {
        phone {
            AccountsContent(
                accounts = listOf(
                    AccountUi(0, "Main", account),
                    AccountUi(1, "Savings", "0x1234567890abcdef1234567890abcdef12345678"),
                ),
                selectedIndex = 0,
                onSelect = {},
                onAdd = {},
                onRename = { _, _ -> },
                onBack = {},
                watchAccounts = listOf(
                    WatchAccountUi(
                        id = "watch-fixture",
                        name = "Cold storage",
                        address = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd",
                        ensName = null,
                    ),
                ),
            )
        }
        save("${prefix()}-accounts-populated.png")
    }

    private fun contactFixture() = ContactRecord(
        id = 1,
        name = "Asha",
        note = "Rent split",
        addresses = listOf(
            ContactAddressRecord(
                "0x1234567890abcdef1234567890abcdef12345678", 8453,
            ),
        ),
    )

    @Test
    fun captureContactsPopulated() {
        phone {
            ContactsContent(
                contacts = listOf(
                    contactFixture(),
                    ContactRecord(
                        id = 2,
                        name = "Ravi",
                        note = "",
                        addresses = listOf(
                            ContactAddressRecord(
                                "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd", null,
                            ),
                            ContactAddressRecord(
                                "0x9999999999999999999999999999999999999999", 1,
                            ),
                        ),
                    ),
                ),
                onOpen = {},
                onAdd = {},
                onBack = {},
            )
        }
        save("${prefix()}-contacts-populated.png")
    }

    @Test
    fun captureContactPage() {
        phone {
            ContactPageContent(
                contact = contactFixture(),
                entries = emptyList(),
                totals = ContactHistory.Totals(2, 1, 0, null),
                fiatCurrency = FiatCurrency.USD,
                fxRate = BigDecimal.ONE,
                onSend = {},
                onShare = {},
                onOpenEntry = {},
                onEdit = {},
                onBack = {},
            )
        }
        save("${prefix()}-contact-page.png")
    }

    @Test
    fun captureContactEditor() {
        phone {
            ContactEditorContent(
                initial = contactFixture(),
                onSave = { _, _, _ -> },
                onDelete = {},
                onBack = {},
            )
        }
        save("${prefix()}-contact-editor.png")
    }

    @Test
    fun captureAddTokenPreview() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                AddTokenPreviewContent(
                    preview = TokenRepository.CustomTokenPreview(
                        info = TokenInfo(
                            chainId = 8453,
                            contract = "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
                            symbol = "USDC",
                            name = "USD Coin",
                            decimals = 6,
                        ),
                        screen = null,
                    ),
                    chainName = "Base",
                    ackScreenFailure = false,
                    onAckScreenFailure = {},
                    saving = false,
                    saveError = null,
                    onSave = {},
                )
            }
        }
        save("${prefix()}-add-token-preview.png")
    }

    private fun phoneDark(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    @Test
    fun captureDappSheet() {
        phone {
            DiscoverContent(
                onBack = {}, onScan = {},
            )
        }
        rule.onNodeWithTag("discover-row-uniswap").performClick()
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("discover-open-site"), 5_000,
        )
        Thread.sleep(1_500)
        // Sheet proof is semantic: captureToImage cannot
        // render the ModalBottomSheet dialog window (both
        // roots return the list behind it, verified
        // 2026-12-12), so no sheet PNG is shipped rather
        // than a mislabelled list capture. The open-site
        // action above proves the sheet composed.
    }

    @Test
    fun captureDappsDark() {
        phoneDark {
            DiscoverContent(
                onBack = {}, onScan = {},
            )
        }
        save("${prefix()}-dapps-dark.png")
    }

    @Test
    fun captureSearchDark() {
        phoneDark {
            GlobalSearchContent(
                query = "", onQueryChange = {},
                recents = emptyList(), trendingHits = emptyList(),
                trendingFetchedAt = null, trendingFailed = false,
                pasteAddress = null, pasteRegistryHits = emptyList(),
                yourTokens = emptyList(),
                marketState = com.bawa.wallet.ui.WalletViewModel.MarketSearchState.Idle,
                marketCandidates = emptyList(), activity = emptyList(),
                contacts = emptyList(), collectibles = emptyList(),
                dapps = emptyList(), actions = emptyList(),
                hideBalances = false,
                fiatCurrency = com.bawa.wallet.ui.FiatCurrency.USD,
                fxRate = BigDecimal.ONE,
                onBack = {}, onOpenAsset = {}, onOpenMarketCandidate = {},
                onPasteAddToken = {}, onOpenActivity = { _, _ -> },
                onOpenContactRecord = {}, onOpenCollectible = { _, _ -> },
                onOpenDapp = {}, onAction = {}, onOpenTrending = {},
                onRemoveRecent = {}, onClearRecents = {},
                onAddToken = {}, onClearQuery = {},
            )
        }
        save("${prefix()}-search-dark.png")
    }

    @Test
    fun captureScanViewfinder() {
        phone {
            ScanScreen(onScanned = {}, onBack = {})
        }
        Thread.sleep(2_500)
        save("${prefix()}-scan-viewfinder.png")
    }
}
