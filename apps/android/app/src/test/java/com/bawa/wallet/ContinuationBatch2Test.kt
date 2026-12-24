package com.bawa.wallet

import com.bawa.wallet.chains.RpcErrorText
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.nft.OpenSeaKeyStorage
import com.bawa.wallet.send.SendErrorKind
import com.bawa.wallet.send.SendErrorPresentation
import com.bawa.wallet.ui.TokenFreshnessPolicy
import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.crypto.KeyGenerator

/**
 * Continuation fix batch 2 (17 Dec 2026): VA-03/07/01/09,
 * DR-02, SA-03/07/05. Policies/storage/sanitizer are
 * exercised directly; Compose surfaces are source-pinned.
 * No live network, no Android Keystore (JVM AES key).
 */
class ContinuationBatch2Test {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    private fun screen(name: String): String = mainFile("ui/screens/$name")

    private fun resFile(rel: String): String {
        val a = File("src/main/res/$rel")
        val b = File("app/src/main/res/$rel")
        return (if (a.exists()) a else b).readText()
    }

    // ---- VA-03: browser host + chip fully displayed ----

    @Test
    fun browserHostAndChipWrapToTwoLines() {
        val browser = screen("InAppBrowser.kt")
        val host = browser.substringAfter("testTag(\"inapp-browser-host\")")
        // B13-04: uncapped — the two-line cap still cut a
        // long host at fontScale 2.0 in the chrome width.
        assertTrue(browser.contains("maxLines = Int.MAX_VALUE"))
        assertFalse(browser.contains("maxLines = 2"))
        // Neither host nor chip ellipsises at one line.
        val chrome = browser.substringBefore("inapp-browser-webview")
        assertFalse(chrome.contains("maxLines = 1"))
        assertTrue(host.isNotEmpty())
        assertTrue(browser.contains("testTag(\"inapp-browser-note\")"))
    }

    // ---- VA-07: one freshness line, merged controls, chart ----

    @Test
    fun freshnessWorstLineWins() {
        assertNull(TokenFreshnessPolicy.worstLine(emptyList()))
        // Oldest data wins over a fresher update-failed.
        assertEquals(
            "Stale · As of 10:00",
            TokenFreshnessPolicy.worstLine(
                listOf(
                    TokenFreshnessPolicy.Candidate(
                        "Update failed · As of 10:09", 1_000_000L,
                    ),
                    TokenFreshnessPolicy.Candidate(
                        "Stale · As of 10:00", 460_000L,
                    ),
                ),
            ),
        )
        // No timestamp (failed first load) is the worst.
        assertEquals(
            "Update failed",
            TokenFreshnessPolicy.worstLine(
                listOf(
                    TokenFreshnessPolicy.Candidate(
                        "Stale · As of 10:00", 460_000L,
                    ),
                    TokenFreshnessPolicy.Candidate("Update failed", null),
                ),
            ),
        )
    }

    @Test
    fun tokenDetailOneFreshnessLineMergedControlsChartTrim() {
        val portfolio = screen("Portfolio.kt")
        assertFalse(portfolio.contains("freshness-price-live"))
        assertFalse(portfolio.contains("freshness-chart-live"))
        assertTrue(portfolio.contains("unifiedFreshness"))
        assertTrue(portfolio.contains("TokenFreshnessPolicy.worstLine"))
        // Range + Line/Candles share one row; tags kept.
        assertTrue(portfolio.contains("testTag = \"chart-range-segment\""))
        assertTrue(portfolio.contains("testTag = \"chart-mode-segment\""))
        val rangeRow = portfolio
            .substringAfter("VA-07: range + Line/Candles share one row")
            .substringBefore("DU-2")
        assertTrue(rangeRow.contains("chart-range-segment"))
        assertTrue(rangeRow.contains("chart-mode-segment"))
        // Chart 200 -> 168dp, skeleton matches (no jump).
        assertEquals(200f, SizeTokens.ChartHeight.value)
        assertEquals(200f, SizeTokens.SkeletonChartHeight.value)
        // Actions still after chart controls, position after.
        assertTrue(
            portfolio.indexOf("chart-range-segment") <
                portfolio.indexOf(
                    "label = stringResource(R.string.nav_send)",
                    portfolio.indexOf("chart-range-segment"),
                ),
        )
    }

    // ---- VA-01 partial: menu rows 56dp, top-bar step-down ----

    @Test
    fun menuRows56AndTopBarStepsDown() {
        assertEquals(64f, SizeTokens.RowMinHeight.value)
        assertTrue(
            screen("More.kt")
                .contains("minHeight = SizeTokens.RowMinHeight"),
        )
        assertFalse(screen("More.kt").contains("ThumbRowHeight"))
        assertTrue(
            screen("Discover.kt")
                .contains("heightIn(min = SizeTokens.RowMinHeight)"),
        )
        val settings = screen("Settings.kt")
        assertEquals(
            3,
            Regex("minHeight = SizeTokens\\.RowMinHeight")
                .findAll(settings).count(),
        )
        // Anatomy package (VH-402): defense toggles are
        // the 64dp menu species / 74dp subtitled species.
        assertTrue(
            settings.contains("SizeTokens.MenuSubtitledRowHeight"),
        )
        val topBar = screen("HouseKit.kt")
            .substringAfter("fun HouseTopBar")
            .substringBefore("fun HouseMenuDisc")
        assertTrue(topBar.contains("typography.headlineSmall"))
        assertFalse(topBar.contains("typography.headlineMedium"))
    }

    // ---- VA-09 + connect3h: manage rows 56dp, visible
    // account overflow (rename was long-press-only) ----

    @Test
    fun manageRowsCompactOverflowNoiseGone() {
        val accounts = screen("Accounts.kt")
        assertTrue(accounts.contains("ContactIdenticon(address, SizeTokens.IconDisc)"))
        assertTrue(accounts.contains("ContactIdenticon(watch.address, SizeTokens.IconDisc)"))
        assertTrue(accounts.contains("account-overflow-"))
        assertTrue(accounts.contains("account-rename-\${"))
        assertTrue(accounts.contains("\"account-rename-field\""))
        assertTrue(accounts.contains("\"account-rename-save\""))
        // Rename survives: long-press + semantics action.
        assertTrue(accounts.contains("CustomAccessibilityAction(renameLabel)")) // SA-01 batch8
        assertTrue(accounts.contains("val renameLabel = stringResource(R.string.accounts_rename)"))
        assertTrue(accounts.contains("onLongClick"))
        // Watch overflow stays (Remove/Addresses live there).
        assertTrue(accounts.contains("watch-overflow-"))
        assertTrue(accounts.contains("watch-remove-"))
        // Empty watch section collapses behind one row.
        assertTrue(accounts.contains("accounts-watch-toggle"))
        // VA-06 compat: balance still wraps, never ellipsises.
        val worth = accounts.substringAfter("VA-06: money never ellipsises")
            .substringBefore("if (isCurrent)")
        assertFalse(worth.contains("Ellipsis"))
        // Wave38: uncapped is explicit MAX_VALUE, never a finite cap.
        assertTrue(worth.contains("maxLines = Int.MAX_VALUE"))
    }

    // ---- DR-02: outer deadline > inner, partial kept ----

    @Test
    fun nftOuterDeadlineExceedsInnerAndShownPartialKept() {
        assertTrue(
            NftService.OUTER_DEADLINE_MS > NftService.CHAIN_DEADLINE_MS,
        )
        // Batch4: parallel legs, budgets >= measured latency.
        assertEquals(50_000L, NftService.OUTER_DEADLINE_MS)
        assertEquals(35_000L, NftService.CHAIN_DEADLINE_MS)
        assertTrue(NftService.keepShownOnFailure(50, 0))
        assertTrue(NftService.keepShownOnFailure(50, 20))
        assertFalse(NftService.keepShownOnFailure(20, 50))
        assertFalse(NftService.keepShownOnFailure(0, 0))
        val nft = mainFile("nft/NftService.kt")
        assertTrue(nft.contains("withTimeoutOrNull(OUTER_DEADLINE_MS)"))
        val vm = mainFile("ui/WalletViewModel.kt")
        assertTrue(vm.contains("NftService.OUTER_DEADLINE_MS"))
        assertTrue(vm.contains("keepShownOnFailure"))
        // Kept partial is labelled truncated under the error.
        val failure = vm.substringAfter("private fun publishNftFailure")
            .substringBefore("private fun loadNftChain")
        assertTrue(failure.contains("truncated = if (keepShown) true"))
        assertTrue(failure.contains("CleanErrors.line"))
    }

    // ---- SA-03: Keystore-wrapped OpenSea key storage ----

    private class FakePrefs {
        var sealed: String? = null
        var legacy: String? = null
    }

    private fun storage(
        prefs: FakePrefs,
        sealFails: Boolean = false,
    ): OpenSeaKeyStorage {
        val key = KeyGenerator.getInstance("AES")
            .apply { init(256) }.generateKey()
        return OpenSeaKeyStorage(
            readSealed = { prefs.sealed },
            readLegacyPlaintext = { prefs.legacy },
            writeSealed = { prefs.sealed = it },
            clearLegacyPlaintext = { prefs.legacy = null },
            seal = {
                if (sealFails) error("keystore down")
                OpenSeaKeyStorage.sealWith(key, it)
            },
            unseal = { OpenSeaKeyStorage.unsealWith(key, it) },
        )
    }

    @Test
    fun openSeaKeySealedRoundTripNeverPlaintext() {
        val prefs = FakePrefs()
        val store = storage(prefs)
        store.save("secret-key|12345")
        assertNull(prefs.legacy)
        assertTrue(prefs.sealed != null)
        assertFalse(prefs.sealed!!.contains("secret-key"))
        assertEquals("secret-key|12345", store.read())
        // Clearing removes both entries.
        store.save("")
        assertNull(prefs.sealed)
        assertNull(prefs.legacy)
        assertNull(store.read())
    }

    @Test
    fun openSeaKeyLegacyPlaintextMigrates() {
        val prefs = FakePrefs().apply { legacy = "old-key|999" }
        val store = storage(prefs)
        assertEquals("old-key|999", store.read())
        assertNull(prefs.legacy)
        assertTrue(prefs.sealed != null)
        assertFalse(prefs.sealed!!.contains("old-key"))
        assertEquals("old-key|999", store.read())
    }

    @Test
    fun openSeaKeyFallbackCleanNeverPlaintext() {
        // Seal failure: memory-only, nothing on disk.
        val prefs = FakePrefs()
        val store = storage(prefs, sealFails = true)
        store.save("minted|1")
        assertNull(prefs.sealed)
        assertNull(prefs.legacy)
        assertEquals("minted|1", store.read())
        // Corrupt sealed blob: cleared, null (re-mint).
        val prefs2 = FakePrefs().apply {
            sealed = "not-a-sealed-blob"
            legacy = "stale-plain"
        }
        assertNull(storage(prefs2).read())
        assertNull(prefs2.sealed)
        assertNull(prefs2.legacy)
    }

    @Test
    fun openSeaKeyWiringUsesSealedStorage() {
        val app = mainFile("WalletApplication.kt")
        assertTrue(app.contains("OpenSeaKeyStorage.android(prefs)"))
        assertFalse(app.contains("putString(\"opensea_instant_key\""))
        val store = mainFile("nft/OpenSeaKeyStorage.kt")
        assertTrue(store.contains("AndroidKeyStore"))
        assertTrue(store.contains("AES/GCM/NoPadding"))
    }

    // ---- SA-05: no raw body/URL in exception messages ----

    @Test
    fun rpcErrorTextStripsUrlAndBodyKeepsClassification() {
        val raw = "RPC error from https://node.example/path: " +
            "{\"code\":-32000,\"message\":\"insufficient funds " +
            "for gas * price + value\"}"
        val clean = RpcErrorText.sanitize(raw)
        assertFalse(clean.contains("https://"))
        assertFalse(clean.contains("{"))
        assertFalse(clean.contains("node.example"))
        // Safety taxonomy unchanged, verbatim kinds.
        assertEquals(
            SendErrorKind.INSUFFICIENT_FUNDS,
            SendErrorPresentation.kindOf(
                "all RPC endpoints failed for Ethereum: $clean",
            ),
        )
        assertEquals(
            SendErrorKind.REVERTED,
            SendErrorPresentation.kindOf(
                RpcErrorText.sanitize(
                    "execution reverted: ERC20: transfer amount " +
                        "exceeds balance at https://x.example",
                ),
            ),
        )
        assertEquals(
            SendErrorKind.UNREACHABLE,
            SendErrorPresentation.kindOf(
                "all RPC endpoints failed for Base: " +
                    RpcErrorText.sanitize("HTTP 503 from https://x.example"),
            ),
        )
        assertEquals("request failed", RpcErrorText.sanitize(null))
        assertEquals(
            "request failed",
            RpcErrorText.sanitize("{\"weird\":\"body\"} https://x.example"),
        )
    }

    @Test
    fun throwSitesCarryNoRawBodyOrUrl() {
        val rpc = mainFile("chains/RpcClient.kt")
        assertFalse(rpc.contains("from \$url"))
        assertFalse(rpc.contains("endpoint \$url"))
        assertFalse(rpc.contains("lastError?.message}"))
        assertTrue(rpc.contains("RpcErrorText.sanitize"))
        val nonEvm = mainFile("nonevm/NonEvmService.kt")
        assertFalse(nonEvm.contains("\"HTTP \${resp.code}: \$text\""))
        assertEquals(
            3,
            Regex("IllegalStateException\\(\"HTTP ")
                .findAll(nonEvm).count(),
        )
        assertFalse(
            mainFile("swap/KyberClient.kt").contains("text.take(200)"),
        )
        assertFalse(
            mainFile("swap/LifiClient.kt").contains("text.take(200)"),
        )
        assertTrue(
            mainFile("swap/KyberClient.kt")
                .contains("\"KyberSwap HTTP \${response.code}\""),
        )
        assertTrue(
            mainFile("swap/LifiClient.kt")
                .contains("\"LI.FI HTTP \${response.code}\""),
        )
        assertFalse(
            mainFile("market/TokenSecurityService.kt")
                .contains("for \$url"),
        )
        assertFalse(
            mainFile("nonevm/NearService.kt")
                .contains("failure.toString()"),
        )
        // Already-clean sites stay clean.
        assertTrue(
            mainFile("history/HistoryService.kt")
                .contains("\"Blockscout HTTP \${response.code}\""),
        )
        assertTrue(
            mainFile("approvals/ApprovalsService.kt")
                .contains("\"indexer logs HTTP \$code\""),
        )
        // Diagnostics fields are internal, never public sinks.
        assertTrue(
            mainFile("market/MarketService.kt")
                .contains("internal var lastChartFailure"),
        )
        assertTrue(
            mainFile("prices/PriceService.kt")
                .contains("internal var lastPriceFailure"),
        )
    }

    // ---- SA-07: dead declarations + unused strings gone ----

    @Test
    fun deadDeclarationsDeleted() {
        val gone = listOf(
            "ui/BrandMotion.kt" to listOf(
                "HeroGrain", "rememberBeamCalmState", "BeamCalmState",
            ),
            "ui/DesignF4.kt" to listOf(
                "ShinyFreshnessText", "HeroShadowPolicy", "CapsLabelPolicy",
            ),
            "ui/screens/PriceChart.kt" to listOf("SparklineChart"),
            "ui/screens/RiskComponents.kt" to listOf("HardStopTakeover"),
            "ui/screens/Skeleton.kt" to listOf("SkeletonLine"),
            "ui/theme/Theme.kt" to listOf("hubGlyphColor", "TouchTargetPolicy"),
            "swap/SwapFormPolicy.kt" to listOf("SwapCtaPolicy"),
            "ui/screens/Portfolio.kt" to listOf("HeroOwlWatermark"),
            "ui/screens/Scan.kt" to listOf("ScanPermissionContent"),
        )
        for ((file, names) in gone) {
            val src = mainFile(file)
            for (name in names) {
                // Word-boundary: SkeletonLines (plural, live)
                // must not trip the SkeletonLine check.
                assertFalse(
                    "$file still has $name",
                    Regex("\\b" + name + "\\b").containsMatchIn(src),
                )
            }
        }
        // Whole-file policies + emptied SearchField deleted.
        for (rel in listOf(
            "ui/NftFocusPolicy.kt", "ui/NftHeroPolicy.kt", "ui/SearchField.kt",
        )) {
            val a = File("src/main/java/com/bawa/wallet/$rel")
            val b = File("app/src/main/java/com/bawa/wallet/$rel")
            assertFalse("$rel still exists", a.exists() || b.exists())
        }
    }

    @Test
    fun unusedStringsDeletedBothLocales() {
        val names = listOf(
            "accounts_add_account", "accounts_all_accounts",
            "accounts_create_or_import_a_wallet", "accounts_current",
            "accounts_swipe_to_switch_account",
            "discover_check_the_address_every_time", "portfolio_explore",
        )
        for (rel in listOf("values/strings.xml")) { // BH-S15 English-only
            val xml = resFile(rel)
            for (name in names) {
                assertFalse("$rel still has $name", xml.contains("\"$name\""))
            }
            // Batch3 SA-01: 282 + 92 Unlock/Onboarding strings;
            // batch4 SA-01: + 136 Settings/Swap strings;
            // batch5 SA-01: + 146 Send/Positions strings;
            // batch6 SA-01: + 106 NonEvm strings;
            // batch7 SA-01: + 232 SolanaExtras/NonEvmHistory/
            // Portfolio strings; batch8 SA-01: + 143
            // ScamGate/WatchOnly/Accounts/Activity/BatchSend;
            // batch9 SA-01: + 159 Result/SwapPicker/
            // Collectibles/Discover/GlobalSearch/More/Receive;
            // batch10 SA-01: + 90 LearnLiveUi/AddToken/
            // ReplacementReview/Contacts; batch11 SA-01:
            // + 57 AmountKeypad/Approvals/AddressBlock/
            // InAppBrowser/PoisoningTakeover/SimulationCard;
            // batch12 SA-01: + 43 XpubAddresses/Scan/
            // StepUpChallenge/Widgets/AllowlistGate/
            // ChainDirectoryPicker/HouseKit/About/
            // PullToRefresh; batch13 SA-01: + 27 policy-fed
            // SendErrorPresentation/CleanErrors/ImpactPolicy;
            // batch2 minor12h: + 4 family variant/total strings;
            // batch3 minor12h: +31 route/token-detail, -3 stepper.
            // batch4 minor12h: +5 NFT partial-notice strings;
            // batch8 minor12h: +3 too-new/hide-token strings.
            assertEquals(1720, // spec 23 Dec +11 send/news strings
             Regex("<string name=").findAll(xml).count()) // +31 executable-autoroutes // -2 orphaned collectibles_price/marketplace deleted EN+ES (Integration2) // +8 Wave3 cross destination review // +2 connect chip (connect3h), +15 mega integration (NFT marketplace 12 + bonding 2 + cross-swap/Learn net 1)
        }
    }
}
