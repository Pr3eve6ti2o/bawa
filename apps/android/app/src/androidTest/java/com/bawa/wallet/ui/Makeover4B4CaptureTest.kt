package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.TrendingPool
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRepository
import com.bawa.wallet.ui.screens.AddTokenPreviewContent
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.ContactEditorContent
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.ContactsContent
import com.bawa.wallet.ui.screens.DiscoverContent
import com.bawa.wallet.ui.screens.GlobalSearchContent
import com.bawa.wallet.ui.screens.TokenHit
import com.bawa.wallet.ui.screens.TrendingHit
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.discover.DiscoverCatalog
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MAKEOVER IV B4 connect/people captures (test code only).
 * Real-app tour: DApps, Accounts,
 * Contacts (settings + all-contacts), Search, Add token,
 * Scan permission — light, then dark via Appearance.
 * Prefix arg (before-b4 / after-b4-loop1 / after-b4).
 * Run after pm clear; public test mnemonic only; camera
 * permission is never granted (permission state is the
 * designed state under capture, no fake camera capture).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B4CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "after-b4"

    private fun unlockB4() {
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
            runCatching { save("b4-fail-$name.png") }
        }
        // Return to Portfolio tab root without the base
        // recover() (historical: its unlock once waited on
        // the retired "Total · USD" caption; batch R moved
        // it to the hero-total sentinel — this drive is
        // kept as-is).
        runCatching {
            unlockB4()
            var guard = 0
            while (!hasTextNow("Portfolio") && guard < 5) {
                backKey()
                unlockB4()
                guard++
            }
            if (hasTextNow("Portfolio")) clickText("Portfolio")
            unlockB4()
        }
    }

    private fun settingsRow(tag: String) {
        // Dispatches on the tag's current IA home
        // (More row / Browser tab / Settings hub row).
        recover()
        unlockB4()
        openRow(tag)
        Thread.sleep(2_000)
        unlockB4()
    }

    private fun tour(suffix: String) {
        val p = prefix()
        unlockB4()
        clickText("Portfolio")
        Thread.sleep(2_500)

        ownSection("dapps$suffix") {
            settingsRow("nav-browser")
            Thread.sleep(1_500)
            save("$p-real-dapps$suffix.png")
        }
        ownSection("accounts$suffix") {
            settingsRow("more-accounts")
            Thread.sleep(3_000)
            save("$p-real-accounts$suffix.png")
        }
        ownSection("contacts-settings$suffix") {
            // Contacts list via More (current IA).
            settingsRow("more-contacts")
            Thread.sleep(1_500)
            save("$p-real-contacts$suffix.png")
        }
        ownSection("search$suffix") {
            clickText("Portfolio")
            Thread.sleep(1_500)
            clickTag("global-search-entry")
            Thread.sleep(6_000)
            save("$p-real-search$suffix.png")
        }
        ownSection("add-token$suffix") {
            clickText("Portfolio")
            Thread.sleep(1_500)
            clickTag("home-add-token")
            Thread.sleep(1_500)
            save("$p-real-add-token$suffix.png")
        }
        ownSection("scan$suffix") {
            clickText("Portfolio")
            Thread.sleep(1_500)
            clickTag("hero-scan")
            Thread.sleep(2_500)
            save("$p-real-scan$suffix.png")
        }
    }

    @Test
    fun captureConnectPeopleLightAndDark() {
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
        Thread.sleep(5_000)
        tour("")
        clickText("Settings")
        Thread.sleep(1_200)
        clickTag("settings-hub-appearance")
        clickText("Dark")
        backKey()
        tour("-dark")
        log("DONE ${prefix()}")
    }
}

/**
 * B4 harness captures at phone size for populated and
 * empty/loading/error/permission-adjacent states live data
 * may not reach (§21–§23, §26–§29). Fixture data is
 * public/example only — no real holdings, sessions or
 * signatures claimed. Suffix arg "" or "-dark".
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B4HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private val account = "0x1234567890abcdef1234567890abcdef12345678"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"

    private fun contact(id: Long, name: String, addr: String, note: String = "") =
        ContactRecord(id, name, note, listOf(ContactAddressRecord(addr.lowercase())))

    private fun tokenHit(
        symbol: String, name: String, chain: Chain, contract: String?,
        held: Boolean, balance: String,
    ): TokenHit {
        val record = GlobalSearchPolicy.LocalTokenRecord(
            key = GlobalSearchPolicy.tokenKey(chain.chainId, contract),
            chainId = chain.chainId, contract = contract,
            symbol = symbol, name = name, held = held,
            registryVerified = true,
        )
        return TokenHit(
            record,
            AssetRow(
                chain = chain, token = null, symbol = symbol, name = name,
                contract = contract,
                rawBalance = BigInteger(balance),
                decimals = if (symbol == "USDC") 6 else 18,
                usdPrice = BigDecimal("3000"), usdValue = BigDecimal("1500"),
            ),
        )
    }

    @Test
    fun captureHarnessStates() {
        val prefix = arg("prefix", "after-b4")
        val suffix = arg("suffix", "").let { if (it == "light") "" else it }
        var state by mutableStateOf("dapps")
        val contacts = listOf(
            contact(1, "Asha", "0x1111111111111111111111111111111111111111"),
            contact(2, "Ravi", "0x2222222222222222222222222222222222222222"),
            contact(3, "Meera", "0x3333333333333333333333333333333333333333"),
            contact(4, "Kabir", "0x4444444444444444444444444444444444444444"),
        )
        val ethHit = tokenHit("ETH", "Ethereum", Chain.ETHEREUM, null, true, "500000000000000000")
        val usdcHit = tokenHit("USDC", "USD Coin", Chain.BASE, usdc, true, "250000000")
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.padding(Spacing.lg)) {
                        when (state) {
                            "dapps", "dapps-expanded" -> DiscoverContent(
                                onBack = {}, onScan = {},
                            )
                            "dapp-sheet" -> DiscoverContent(
                                onBack = {}, onScan = {},
                                initialDappId = DiscoverCatalog.ENTRIES.first().id,
                            )
                            "accounts-populated" -> AccountsContent(
                                accounts = listOf(
                                    AccountUi(0, "Main", account),
                                    AccountUi(1, "Savings", "0x6666666666666666666666666666666666666666"),
                                    AccountUi(2, "Trading", "0x7777777777777777777777777777777777777777"),
                                ),
                                selectedIndex = 0,
                                onSelect = {}, onAdd = {}, onRename = { _, _ -> }, onBack = {},
                                netWorth = NetWorthPolicy.Combined(
                                    rows = listOf(
                                        NetWorthPolicy.Row(0, "Main", account, true, true, BigDecimal("2450.75"), 0),
                                        NetWorthPolicy.Row(1, "Savings", "0x6666666666666666666666666666666666666", false, true, BigDecimal("1200"), 1),
                                        NetWorthPolicy.Row(2, "Trading", "0x7777777777777777777777777777777777777777", false, false, null, 0, BigDecimal("86.40")),
                                    ),
                                    combinedUsd = BigDecimal("3650.75"),
                                    includedAccounts = 2, totalAccounts = 3,
                                    unpricedHoldings = 1,
                                    includesCurrentNonEvm = false,
                                ),
                                watchAccounts = listOf(
                                    WatchAccountUi(
                                        "0x8888888888888888888888888888888888888888",
                                        "Cold vault",
                                        "0x8888888888888888888888888888888888888888",
                                        null,
                                    ),
                                ),
                            )
                            "accounts-single" -> AccountsContent(
                                accounts = listOf(AccountUi(0, "Main", account)),
                                selectedIndex = 0,
                                onSelect = {}, onAdd = {}, onRename = { _, _ -> }, onBack = {},
                            )
                            "contacts-populated" -> ContactsContent(
                                contacts = contacts, onOpen = {}, onAdd = {}, onBack = {},
                            )
                            "contacts-empty" -> ContactsContent(
                                contacts = emptyList(), onOpen = {}, onAdd = {}, onBack = {},
                            )
                            "contact-page" -> ContactPageContent(
                                contact = contacts[0].copy(note = "Rent split"),
                                entries = listOf(
                                    FeedEntry(
                                        HistoryItem(
                                            chainId = 8453, hash = "0x" + "aa".repeat(32),
                                            timestampMillis = System.currentTimeMillis() - 86_400_000,
                                            direction = Direction.OUT,
                                            counterparty = contacts[0].addresses[0].address,
                                            valueRaw = "120000000", feeWei = "1000",
                                            status = "ok", method = null,
                                            isTokenTransfer = true, tokenContract = usdc,
                                            tokenSymbol = "USDC", tokenDecimals = 6,
                                            pending = false,
                                        ),
                                        Chain.BASE, BigDecimal("120"),
                                    ),
                                ),
                                totals = ContactHistory.Totals(3, 1, 0, System.currentTimeMillis() - 86_400_000),
                                fiatCurrency = FiatCurrency.USD, fxRate = BigDecimal.ONE,
                                onSend = {}, onShare = {}, onOpenEntry = {},
                                onEdit = {}, onBack = {},
                            )
                            "contact-editor" -> ContactEditorContent(
                                initial = contacts[0],
                                onSave = { _, _, _ -> }, onDelete = {}, onBack = {},
                            )
                            "search-idle", "search-results", "search-noresults",
                            "search-offline", "search-paste" -> {
                                val idle = state == "search-idle" || state == "search-offline"
                                GlobalSearchContent(
                                    query = when (state) {
                                        "search-results" -> "usd"
                                        "search-noresults" -> "zzzz"
                                        "search-paste" -> "0x9999999999999999999999999999999999999999"
                                        else -> ""
                                    },
                                    onQueryChange = {},
                                    recents = if (state == "search-idle") listOf(usdcHit) else emptyList(),
                                    trendingHits = if (state == "search-idle") listOf(
                                        TrendingHit(
                                            TrendingPool(
                                                chainId = 8453, poolName = "USDC / WETH",
                                                baseContract = usdc, baseSymbol = "USDC",
                                                baseName = "USD Coin",
                                                priceUsd = BigDecimal("1.00"),
                                            ), usdcHit,
                                        ),
                                    ) else emptyList(),
                                    trendingFetchedAt = if (idle) 1L else null,
                                    trendingFailed = state == "search-offline",
                                    pasteAddress = if (state == "search-paste") {
                                        "0x9999999999999999999999999999999999999999"
                                    } else null,
                                    pasteRegistryHits = emptyList(),
                                    yourTokens = when (state) {
                                        "search-idle" -> listOf(ethHit, usdcHit)
                                        "search-results" -> listOf(usdcHit)
                                        else -> emptyList()
                                    },
                                    marketState = WalletViewModel.MarketSearchState.Idle,
                                    marketCandidates = if (state == "search-results") listOf(
                                        MarketTokenCandidate(
                                            chainId = 1, contract = usdc, symbol = "USDC",
                                            name = "USD Coin", priceUsd = BigDecimal("1.00"),
                                            changeH24 = BigDecimal("0.02"), liquidityUsd = null,
                                        ),
                                    ) else emptyList(),
                                    activity = emptyList(),
                                    contacts = if (state == "search-results") listOf(
                                        GlobalSearchPolicy.ContactRecord(
                                            "Asha", contacts[0].addresses[0].address, false, null,
                                        ),
                                    ) else emptyList(),
                                    collectibles = emptyList(),
                                    dapps = if (state == "search-results") {
                                        DiscoverCatalog.ENTRIES.take(1)
                                    } else emptyList(),
                                    actions = if (state == "search-results") {
                                        GlobalSearchPolicy.searchActions("usd").take(1)
                                    } else emptyList(),
                                    hideBalances = false,
                                    fiatCurrency = FiatCurrency.USD, fxRate = BigDecimal.ONE,
                                    onBack = {}, onOpenAsset = {},
                                    onOpenMarketCandidate = {}, onPasteAddToken = {},
                                    onOpenActivity = { _, _ -> }, onOpenContactRecord = {},
                                    onOpenCollectible = { _, _ -> }, onOpenDapp = {},
                                    onAction = {}, onOpenTrending = {},
                                    onRemoveRecent = {}, onClearRecents = {},
                                    onAddToken = {}, onClearQuery = {},
                                )
                            }
                            "addtoken-preview-safe", "addtoken-preview-danger" ->
                                AddTokenPreviewContent(
                                    preview = TokenRepository.CustomTokenPreview(
                                        info = TokenInfo(8453, usdc, "USDC", "USD Coin", 6),
                                        screen = if (state == "addtoken-preview-safe") {
                                            ScreenResult(ScreenLevel.SAFE, emptyList())
                                        } else {
                                            ScreenResult(
                                                ScreenLevel.UNAVAILABLE, emptyList(),
                                                FailureKind.PERMANENT,
                                            )
                                        },
                                    ),
                                    chainName = "Base",
                                    ackScreenFailure = false,
                                    onAckScreenFailure = {},
                                    saving = false, saveError = null, onSave = {},
                                )
                            else -> Unit
                        }
                    }
                }
            }
        }
        fun shot(name: String, waitMs: Long = 1_500) {
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            saveRootCapture(rule, "$prefix-$name$suffix.png")
        }
        shot("dapps", 2_500)
        shot("dapps-expanded")
        runCatching {
            rule.onNodeWithTag("discover-see-all").performScrollTo().performClick()
            Thread.sleep(1_200)
        }
        saveRootCapture(rule, "$prefix-dapps-expanded$suffix.png")
        state = "dapps"
        Thread.sleep(1_500)
        runCatching {
            rule.onNodeWithTag(
                "discover-row-" + DiscoverCatalog.ENTRIES.first().id,
            ).performScrollTo().performClick()
        }
        Thread.sleep(2_500)
        rule.waitForIdle()
        run {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            val dir = ctx.getExternalFilesDir(null)!!.apply { mkdirs() }
            val bmp = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().uiAutomation.takeScreenshot()
            java.io.FileOutputStream(
                java.io.File(dir, "$prefix-dapp-sheet$suffix.png"),
            ).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        shot("accounts-populated", 2_000)
        runCatching {
            rule.onRoot().performTouchInput { swipeUp() }
            Thread.sleep(800)
            rule.onRoot().performTouchInput { swipeUp() }
            Thread.sleep(800)
        }
        saveRootCapture(rule, "$prefix-accounts-watch$suffix.png")
        shot("accounts-single")
        shot("contacts-populated")
        shot("contacts-empty")
        shot("contact-page", 2_000)
        shot("contact-editor")
        shot("search-idle", 2_500)
        shot("search-results")
        shot("search-noresults")
        shot("search-offline")
        shot("search-paste")
        shot("addtoken-preview-safe")
        shot("addtoken-preview-danger")
    }
}
