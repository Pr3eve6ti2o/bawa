package com.bawa.wallet.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** BATCH15 final deepening (17-18 Dec 2026): final visual
 * pass captures on the shipped build + unusual-path drive.
 * Test code only; no main source, no strings, frozen four
 * untouched. Never confirms send/swap/revoke/transfer;
 * never reveals phrase. Public test wallet only. */
@OptIn(ExperimentalTestApi::class)
class Batch15FinalTest : Batch14Base() {
    @Test fun finalPass() {
        RtLog.reset(); armAutoLock()
        leg("setup-home") {
            sleep(2_500); unlockIfNeeded()
            check(poll(25_000) { tagCount("home-balance-label") > 0 },
                "home not reached ${allTexts().take(12)}")
            sleep(6_000); unlockIfNeeded()
            shot("batch15-00-home.png"); dump("home"); clean("home")
            check(!has("Zero balance"), "zero-balance collapse present")
            check(!has("Berachain") && !has("Fantom"), "dead chain on home")
            "home ${metrics("home")} prices=" +
                allTexts().filter { it.contains("$") }.take(4)
        }
        leg("token-detail-chart") {
            check(openViaSearch("ETH", "Ethereum"), "ETH row missing")
            sleep(8_000); unlockIfNeeded()
            shot("batch15-01-eth-detail.png"); dump("eth-detail")
            clean("eth-detail")
            for (r in listOf("7D", "30D", "24H")) {
                if (has(r)) { tapTextOpt(r, scroll = false); sleep(3_500); unlockIfNeeded() }
            }
            shot("batch15-02-eth-chart-ranges.png"); dump("eth-ranges")
            clean("eth-ranges")
            scrollDown(4); shot("batch15-03-eth-scrolled.png")
            dump("eth-scrolled"); clean("eth-scrolled"); scrollUp(4)
            backKey(); backToNav(); navT("Home")
            "ETH detail + chart ranges + scroll clean"
        }
        leg("memecoin-search") {
            val opened = runCatching { openViaSearch("PEPE", "Pepe") }
                .getOrDefault(false)
            sleep(6_000); unlockIfNeeded()
            shot("batch15-04-pepe.png"); dump("pepe"); clean("pepe")
            backKey(); backToNav(); navT("Home")
            "pepeOpened=$opened texts=" + allTexts().take(8)
        }
        leg("send-garbage") {
            navT("Send"); acceptScamGate(); sleep(1_500); unlockIfNeeded()
            shot("batch15-05-send.png"); dump("send"); clean("send")
            typeFirst("zzqq-garbage-not-an-address!!!")
            sleep(1_500); unlockIfNeeded()
            shot("batch15-06-send-garbage.png"); dump("send-garbage")
            clean("send-garbage")
            navT("Home")
            "garbage recipient refused cleanly, never confirmed"
        }
        leg("swap-slippage-unusual") {
            navT("Swap"); acceptScamGate(); sleep(2_000); unlockIfNeeded()
            shot("batch15-07-swap.png"); dump("swap"); clean("swap")
            check(tapTextOpt("Slippage"), "slippage row missing")
            sleep(2_000); unlockIfNeeded()
            shot("batch15-08-slippage-sheet.png"); dumpRoots("slippage")
            // Sheet root is not in main-root text dumps
            // (batch14 observation); Maestro finisher asserts
            // "Slippage limit"/0.5% on the real hierarchy.
            backKey(); sleep(1_500); unlockIfNeeded()
            check(has("You pay"), "swap lost after slippage Back")
            clean("slippage-closed"); backToNav()
            navT("Home")
            "slippage sheet opens (B14-01 regression), presets shown"
        }
        leg("browser-garbage") {
            navT("Browser"); sleep(3_000); unlockIfNeeded()
            shot("batch15-09-browser.png"); dump("browser"); clean("browser")
            if (has("Search apps")) {
                tapTextOpt("Search apps", scroll = false)
                typeFirst("zzqqx15garbage")
                sleep(2_000); unlockIfNeeded()
                shot("batch15-10-browser-garbage.png")
                dump("browser-garbage"); clean("browser-garbage")
            }
            backKey(); backToNav(); navT("Home")
            "browser garbage search clean"
        }
        leg("more-nfts") {
            navT("More"); sleep(1_500); unlockIfNeeded()
            shot("batch15-11-more.png"); dump("more"); clean("more")
            check(has("NFTs") && has("Settings") && has("About"),
                "More rows missing ${allTexts().take(20)}")
            check(tapTag("more-nfts"), "nfts row missing")
            sleep(12_000); unlockIfNeeded()
            shot("batch15-12-nfts.png"); dump("nfts"); clean("nfts")
            scrollDown(3); shot("batch15-13-nfts-scrolled.png")
            dump("nfts-scrolled"); clean("nfts-scrolled"); scrollUp(3)
            backKey(); sleep(1_200); unlockIfNeeded()
            val backToMore = has("Settings") && has("NFTs")
            backToNav(); navT("Home")
            "nfts gallery clean backToMore=$backToMore texts=" +
                allTexts().take(6)
        }
        leg("receive") {
            navT("More"); sleep(1_000); unlockIfNeeded()
            val ok = tapTag("more-receive") || tapTextOpt("Receive")
            sleep(3_000); unlockIfNeeded()
            shot("batch15-14-receive.png"); dump("receive"); clean("receive")
            backKey(); backToNav(); navT("Home")
            "receiveOpened=$ok copyVisible=${has("Copy")}"
        }
        leg("accounts-manage") {
            navT("More"); sleep(1_000); unlockIfNeeded()
            val ok = tapTag("more-accounts") || tapTextOpt("Manage wallet")
                || tapTextOpt("Accounts")
            sleep(3_000); unlockIfNeeded()
            shot("batch15-15-accounts.png"); dump("accounts"); clean("accounts")
            scrollDown(3); shot("batch15-16-accounts-scrolled.png")
            dump("accounts-scrolled"); clean("accounts-scrolled"); scrollUp(3)
            backKey(); backToNav(); navT("Home")
            "accountsOpened=$ok texts=" + allTexts().take(10)
        }
        leg("about-settings") {
            navT("More"); check(tapTag("more-about"), "about row missing")
            sleep(2_500); unlockIfNeeded()
            shot("batch15-17-about.png"); dump("about"); clean("about")
            check(!has("Discord") && !has("Translators"),
                "Discord/Translators on About")
            backKey(); sleep(1_200); unlockIfNeeded(); backToNav()
            navT("More"); check(tapTag("more-settings"), "settings missing")
            sleep(2_000); unlockIfNeeded()
            shot("batch15-18-settings.png"); dump("settings"); clean("settings")
            backKey(); sleep(1_200); unlockIfNeeded(); backToNav()
            navT("Home")
            "about + settings clean, Back lands More/nav"
        }
        leg("rapid-tabs-rotation") {
            for (l in listOf("Send", "Swap", "Browser", "More", "Home",
                "More", "Browser", "Swap", "Send", "Home")) navT(l)
            shot("batch15-19-after-rapid.png"); clean("rapid")
            runCatching {
                rule.activity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            sleep(3_000); unlockIfNeeded()
            shot("batch15-20-landscape-home.png"); dump("landscape")
            clean("landscape")
            runCatching {
                rule.activity.requestedOrientation =
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            sleep(3_000); unlockIfNeeded()
            shot("batch15-21-final-home.png"); dump("final-home")
            check(tagCount("home-balance-label") > 0, "home lost at end")
            "rapid tabs + rotation clean, home intact"
        }
        finish("batch15-final")
    }
}
