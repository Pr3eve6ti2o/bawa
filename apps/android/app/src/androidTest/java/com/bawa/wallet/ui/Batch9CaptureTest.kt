package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** BATCH9 captures (THOROUGH P1/P3/P4/P5): NFT unified gallery
 * Search+badge, About vs reference, Manage Account/Total
 * assets, Night sections, token detail, Browser text.
 * Test code only; no main source. Captures use captureToImage
 * WITHOUT waitForIdle — batch8 NFT leg died ComposeNotIdle
 * on the animated gallery; sleep+poll instead. */
@OptIn(ExperimentalTestApi::class)
class Batch9CaptureTest : RtBase() {
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun shot(name: String) {
        try {
            val bitmap = runCatching {
                rule.onRoot().captureToImage().asAndroidBitmap()
            }.getOrElse {
                val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
                rule.onAllNodes(isRoot())[roots.size - 1]
                    .captureToImage().asAndroidBitmap()
            }
            val dir = InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
            FileOutputStream(File(dir, name)).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            RtLog.line("SHOT $name ${bitmap.width}x${bitmap.height}")
        } catch (t: Throwable) {
            RtLog.line("SHOT-FAIL $name ${t.javaClass.simpleName}: ${t.message?.take(160)}")
        }
    }

    private fun sleep(ms: Long) = Thread.sleep(ms)

    private fun unlockIfNeeded() {
        if (has("Welcome back")) {
            runCatching {
                rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
                rule.onNodeWithText("Unlock").performClick()
            }
            sleep(2_500)
        }
    }

    private fun tap(label: String, scroll: Boolean = false) {
        unlockIfNeeded()
        val nodes = rule.onAllNodesWithText(label)
        if (scroll) runCatching { nodes[0].performScrollTo() }
        nodes[0].performClick()
        sleep(1_400); unlockIfNeeded()
    }

    private fun nav(label: String) {
        unlockIfNeeded()
        tapBottomNav(rule, label); sleep(900); unlockIfNeeded()
    }

    private fun swipe() {
        runCatching {
            rule.onRoot().performTouchInput {
                swipeUp(startY = height * 0.78f, endY = height * 0.32f)
            }
        }
        sleep(800); unlockIfNeeded()
    }

    private fun badgeCount(): Int = runCatching {
        rule.onAllNodes(
            SemanticsMatcher("nft-chain-badge") {
                it.config.getOrNull(SemanticsProperties.TestTag)
                    ?.startsWith("nft-chain-badge-") == true
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes().size
    }.getOrDefault(-1)

    private fun tagCount(tag: String): Int = runCatching {
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    }.getOrDefault(-1)

    @Test fun batch9Captures() {
        RtLog.reset()
        // Arm 30-min auto-lock BEFORE import so the 1-min
        // default timer never arms (run2 locked mid-NFT-search).
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        leg("setup-import-or-unlock") {
            sleep(2_000)
            if (has("Create new wallet")) {
                shot("batch9-00-welcome.png"); dump("welcome")
                rule.onNodeWithText("Import recovery phrase").performClick()
                rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
                rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
                rule.onNodeWithText("Continue").performClick()
                rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
                val f = rule.onAllNodes(hasSetTextAction())
                f[0].performTextInput("test-password-1")
                f[1].performTextInput("test-password-1")
                rule.onNodeWithText("Create wallet").performClick()
                rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
                rule.onNodeWithTag("ready-skip").performClick()
            } else unlockIfNeeded()
            rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 25_000)
            runCatching {
                rule.activity.getSharedPreferences(
                    com.bawa.wallet.SettingsPrefs.NAME,
                    android.content.Context.MODE_PRIVATE,
                ).edit().putInt("autolock_minutes", 30).apply()
            }
            sleep(10_000); unlockIfNeeded()
            shot("batch9-01-home.png"); dump("home")
            check(!has("Berachain") && !has("Fantom"), "dead chain on home")
            "home reached, prices=" + allTexts().filter { it.contains("$") }.take(6)
        }
        leg("token-detail-eth") {
            nav("Home")
            rule.onNodeWithTag("global-search-entry").performClick()
            sleep(1_200); unlockIfNeeded()
            runCatching {
                rule.onNodeWithTag("global-search-field").performClick()
                rule.onNode(hasSetTextAction()).performTextInput("ETH")
            }
            sleep(2_500); unlockIfNeeded()
            shot("batch9-02-search-eth.png"); dump("search-eth")
            check(has("Ethereum"), "Ethereum search row missing")
            rule.onAllNodesWithText("Ethereum")[0].performClick()
            sleep(9_000); unlockIfNeeded()
            shot("batch9-03-eth-detail.png"); dump("eth-detail")
            val plot = tagCount("chart-plot")
            check(has("Send") && has("Swap") && has("Receive"),
                "detail actions missing: ${allTexts().take(30)}")
            swipe(); shot("batch9-04-eth-detail-scroll.png"); dump("eth-scroll")
            "chart-plot nodes=$plot actions visible"
        }
        back(); sleep(800)
        leg("browser-text") {
            nav("Browser"); sleep(3_500); unlockIfNeeded()
            shot("batch9-05-browser.png"); dump("browser")
            runCatching { rule.onNodeWithText("About this list").performScrollTo() }
            sleep(1_200); unlockIfNeeded()
            shot("batch9-06-browser-scroll.png"); dump("browser-scroll")
            swipe(); shot("batch9-07-browser-scroll2.png"); dump("browser-scroll2")
            check(has("News") || has("Uniswap") || has("Search apps"),
                "browser content missing")
            check(!has("Exception") && !has("403"), "raw error on browser")
            "browser list+scroll captured"
        }
        leg("more-menu") {
            nav("More"); sleep(1_200)
            shot("batch9-08-more.png"); dump("more")
            check(has("NFTs") && has("Accounts") && has("About"),
                "More rows missing: ${allTexts().take(30)}")
            check(has("additional feature"), "Additional features row missing in More")
            "More rows present, Mini features only"
        }
        leg("nft-unified-gallery-search-badge") {
            tap("NFTs")
            sleep(3_000); unlockIfNeeded()
            shot("batch9-09-nfts-loading.png"); dump("nfts-loading")
            // Poll-settle up to ~45s for search field + grid/empty.
            val end = System.currentTimeMillis() + 45_000
            while (System.currentTimeMillis() < end) {
                unlockIfNeeded()
                if (tagCount("nft-search") > 0 &&
                    (tagCount("nft-unified-grid") > 0 ||
                        has("No collectibles") || has("collectibles found") ||
                        badgeCount() > 0)
                ) break
                sleep(2_000)
            }
            sleep(6_000); unlockIfNeeded()
            shot("batch9-10-nfts-gallery.png"); dump("nfts-gallery")
            val badges = badgeCount(); val grid = tagCount("nft-unified-grid")
            RtLog.line("nft badges=$badges grid=$grid search=${tagCount("nft-search")}")
            check(tagCount("nft-search") > 0 || has("Search collectibles"),
                "NFT search missing")
            check(!has("Ethereum · 0"), "chain chips present")
            check(!allTexts().any { it.startsWith("NFTs aren't available on") },
                "unavailable wall present")
            // Exercise Search.
            runCatching {
                rule.onNodeWithTag("nft-search").performClick()
                rule.onNode(hasSetTextAction()).performTextInput("Condor")
            }
            sleep(2_500); unlockIfNeeded()
            shot("batch9-11-nfts-search.png"); dump("nfts-search")
            val filtered = badgeCount()
            RtLog.line("nft search Condor badges=$filtered condor=${has("Condor")} collectible1=${has("Collectible #1")}")
            runCatching { rule.onNode(hasSetTextAction()).performTextClearance() }
            sleep(1_500); unlockIfNeeded()
            shot("batch9-12-nfts-scroll.png"); dump("nfts-cleared")
            "unified gallery search kept badges=$badges grid=$grid"
        }
        sleep(500)
        leg("manage-account-total-assets") {
            nav("More"); tap("Accounts", scroll = true)
            sleep(5_000); unlockIfNeeded()
            shot("batch9-13-manage-wallet.png"); dump("manage")
            check(has("Manage wallet"), "Manage wallet title missing")
            check(has("Total assets"), "Total assets missing")
            check(has("Account 1"), "Account 1 missing")
            swipe(); shot("batch9-14-manage-scroll.png"); dump("manage-scroll")
            // Search filter if field present.
            val searched = runCatching {
                rule.onNode(hasSetTextAction()).performClick()
                rule.onNode(hasSetTextAction()).performTextInput("Account 1")
                sleep(1_800); unlockIfNeeded()
                shot("batch9-15-manage-search.png"); dump("manage-search")
                rule.onNode(hasSetTextAction()).performTextClearance()
                true
            }.getOrDefault(false)
            "Total assets + Account 1 present, searchExercised=$searched"
        }
        runCatching { rule.onNodeWithTag("accounts-close").performClick() }
        sleep(1_200); unlockIfNeeded()
        leg("about-vs-reference") {
            nav("More"); tap("About", scroll = true)
            sleep(2_000); unlockIfNeeded()
            shot("batch9-16-about.png"); dump("about")
            swipe(); shot("batch9-17-about-scroll.png"); dump("about-scroll")
            check(has("Package name"), "Package name row missing")
            check(has("License"), "License row missing")
            check(!has("Discord") && !has("Translators") && !has("Telegram"),
                "forbidden About row present")
            "About rows present, no Discord/Translators/Telegram"
        }
        back(); sleep(800)
        leg("night-mode-sections") {
            nav("More"); tap("Settings", scroll = true)
            sleep(1_800); unlockIfNeeded()
            shot("batch9-18-settings.png"); dump("settings")
            runCatching { rule.onNodeWithTag("settings-hub-appearance").performScrollTo() }
            runCatching { rule.onNodeWithTag("settings-hub-appearance").performClick() }
                .onFailure { tap("Appearance", scroll = true) }
            sleep(1_800); unlockIfNeeded()
            shot("batch9-19-appearance.png"); dump("appearance")
            rule.onNodeWithTag("appearance-mode-night").performClick()
            sleep(2_500); unlockIfNeeded()
            shot("batch9-20-appearance-night.png"); dump("appearance-night")
            back(); sleep(1_000); unlockIfNeeded()
            nav("Home"); sleep(4_000); unlockIfNeeded()
            shot("batch9-21-night-home.png"); dump("night-home")
            nav("Browser"); sleep(3_000); unlockIfNeeded()
            shot("batch9-22-night-browser.png"); dump("night-browser")
            nav("More"); sleep(1_200)
            shot("batch9-23-night-more.png"); dump("night-more")
            tap("NFTs"); sleep(12_000); unlockIfNeeded()
            shot("batch9-24-night-nfts.png"); dump("night-nfts")
            sleep(500)
            nav("More"); tap("Accounts", scroll = true); sleep(4_000); unlockIfNeeded()
            shot("batch9-25-night-manage.png"); dump("night-manage")
            runCatching { rule.onNodeWithTag("accounts-close").performClick() }
            sleep(1_200); unlockIfNeeded()
            nav("More"); tap("About", scroll = true); sleep(1_800); unlockIfNeeded()
            shot("batch9-26-night-about.png"); dump("night-about")
            back(); sleep(800)
            // Token detail at night via Home search.
            nav("Home")
            runCatching {
                rule.onNodeWithTag("global-search-entry").performClick()
                sleep(1_200); unlockIfNeeded()
                rule.onNodeWithTag("global-search-field").performClick()
                rule.onNode(hasSetTextAction()).performTextInput("ETH")
                sleep(2_500); unlockIfNeeded()
                rule.onAllNodesWithText("Ethereum")[0].performClick()
                sleep(8_000); unlockIfNeeded()
                shot("batch9-27-night-eth-detail.png"); dump("night-eth")
            }
            "night home/browser/more/nfts/manage/about/eth captured"
        }
        leg("restore-light") {
            back(); sleep(800)
            nav("More"); tap("Settings", scroll = true); sleep(1_500)
            runCatching { rule.onNodeWithTag("settings-hub-appearance").performScrollTo() }
            runCatching { rule.onNodeWithTag("settings-hub-appearance").performClick() }
                .onFailure { tap("Appearance", scroll = true) }
            sleep(1_500)
            rule.onNodeWithTag("appearance-mode-light").performClick()
            sleep(2_000); unlockIfNeeded()
            shot("batch9-28-restored-light.png"); dump("restored-light")
            "appearance restored to Light"
        }
        finish("batch9")
    }
}
